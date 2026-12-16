package com.smartspend.ai.data

class TransactionRepository(private val dao: TransactionDao, val planning: PlanningDao, val money: MoneyDao, private val deleted: DeletedTransactionDao) {
    val transactions = dao.observeAll()
    val budgets = planning.observeBudgets()
    val goals = planning.observeGoals()
    val cardBills = planning.observeCardBills()
    val scheduled = money.observeScheduled()
    val ious = money.observeIous()
    val loans = money.observeLoans()
    val assets = money.observeAssets()
    val templates = money.observeTemplates()

    companion object {
        fun from(context: android.content.Context): TransactionRepository {
            val db = SmartSpendDatabase.get(context)
            return TransactionRepository(db.transactions(), db.planning(), db.money(), db.deleted())
        }
    }

    /** Applies a learned merchant or VPA rule (if any) before saving an auto-detected transaction. */
    suspend fun applyMerchantRule(txn: Transaction): Transaction {
        val key = ruleKeyFor(txn.merchant, txn.rawBody) ?: return txn
        val rule = planning.getRule(key) ?: return txn
        if (rule.type != null && rule.type != txn.type) return txn
        if (rule.type == null && txn.type == TransactionType.DEBIT && (rule.category == Category.INCOME || rule.category == Category.REFUND)) return txn
        return txn.copy(category = rule.category, customCategory = rule.customCategory)
    }
    suspend fun learnMerchantRule(
        merchant: String?,
        category: Category,
        customCategory: String?,
        type: TransactionType? = null,
        rawBody: String? = null
    ) {
        val key = ruleKeyFor(merchant, rawBody) ?: return
        planning.upsertRule(MerchantRule(key, category, customCategory, type))
    }

    /**
     * After you change one transaction's category, moves your other payments at the same shop or VPA too.
     * Returns how many others changed.
     */
    suspend fun applyCategoryToMerchant(
        sourceId: Long,
        merchant: String?,
        category: Category,
        customCategory: String?,
        type: TransactionType = TransactionType.DEBIT,
        rawBody: String? = null
    ): Int {
        val key = ruleKeyFor(merchant, rawBody) ?: return 0
        val ids = dao.getAll().filter {
            it.id != sourceId && it.type == type && ruleKeyFor(it.merchant, it.rawBody) == key &&
                (it.category != category || it.customCategory != customCategory)
        }.map { it.id }
        if (ids.isNotEmpty()) dao.updateCategoryMany(ids, category, customCategory, type)
        return ids.size
    }
    suspend fun updateReceipt(id: Long, path: String?) = dao.updateReceipt(id, path)

    /** Saves a hand-entered transaction (also used by templates and scheduled entries). */
    suspend fun addManual(
        amountPaise: Long, type: TransactionType, category: Category, merchant: String?,
        customCategory: String? = null, paymentMode: PaymentMode = PaymentMode.CASH,
        occurredAt: Long = System.currentTimeMillis(), fingerprint: String? = null,
        originalCurrency: String? = null, originalAmountMinor: Long? = null, notes: String? = null
    ): Long = dao.insert(
        Transaction(
            amountPaise = amountPaise, type = type, category = category, customCategory = customCategory,
            merchant = merchant?.ifBlank { null }, occurredAt = occurredAt, source = TransactionSource.MANUAL,
            sender = null,
            fingerprint = fingerprint ?: sha256("manual|${System.nanoTime()}|$amountPaise|$merchant|$category"),
            originalCurrency = originalCurrency, originalAmountMinor = originalAmountMinor,
            paymentMode = paymentMode, notes = notes
        )
    )

    suspend fun addTemplateEntry(t: QuickTemplate): Long {
        money.bumpTemplate(t.id)
        return addManual(t.amountPaise, t.type, t.category, t.label, t.customCategory, t.paymentMode)
    }

    private fun sha256(value: String) = java.security.MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    /**
     * Adds every scheduled entry that has come due (catching up on missed months) and moves
     * each schedule to its next date. Safe to call repeatedly: entries use a fixed fingerprint.
     * Returns the entries added.
     */
    suspend fun runScheduled(today: java.time.LocalDate = java.time.LocalDate.now()): List<Pair<ScheduledTxn, Long>> {
        val added = mutableListOf<Pair<ScheduledTxn, Long>>()
        val zone = java.time.ZoneId.systemDefault()
        money.getScheduled().filter { it.active }.forEach { s ->
            var next = s.nextDate
            var guard = 0
            while (next <= today.toEpochDay() && guard++ < 24) {
                val date = java.time.LocalDate.ofEpochDay(next)
                val id = addManual(
                    amountPaise = s.amountPaise, type = s.type, category = s.category, merchant = s.label,
                    customCategory = s.customCategory, paymentMode = s.paymentMode,
                    occurredAt = date.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
                    fingerprint = "scheduled|${s.id}|$next", notes = "Added automatically (scheduled)"
                )
                if (id > 0) added += s to s.amountPaise
                next = com.smartspend.ai.domain.Schedules.nextDate(date, s.dayOfMonth, s.intervalMonths).toEpochDay()
            }
            if (next != s.nextDate) money.upsertScheduled(s.copy(nextDate = next))
        }
        return added
    }

    /**
     * Fills in payment modes and (re)detects self-transfers and ATM withdrawals for all
     * transactions. Rows whose transfer flag the user set by hand are left alone.
     */
    suspend fun reclassify() {
        val all = dao.getAll()
        val purgeIds = mutableListOf<Long>()
        val upgradeCardIds = mutableListOf<Long>()
        all.forEach { t ->
            if (t.source == TransactionSource.SMS && !t.rawBody.isNullOrBlank()) {
                if (com.smartspend.ai.sms.FinancialSmsParser.isRejectedNonTransaction(t.rawBody)) {
                    purgeIds += t.id
                    return@forEach
                }
                val reparsed = com.smartspend.ai.sms.FinancialSmsParser.parse(t.sender, t.rawBody, t.occurredAt)
                if (reparsed != null) {
                    if (!t.isCreditCard && reparsed.isCreditCard) upgradeCardIds += t.id
                    if (!reparsed.merchant.isNullOrBlank() &&
                        !reparsed.merchant.equals(com.smartspend.ai.sms.Categorizer.QR_MERCHANT, ignoreCase = true) &&
                        (t.merchant.isNullOrBlank() ||
                            t.merchant.equals(com.smartspend.ai.sms.Categorizer.QR_MERCHANT, ignoreCase = true) ||
                            (com.smartspend.ai.sms.Categorizer.brandOf(reparsed.merchant) != null && reparsed.merchant != t.merchant))
                    ) {
                        dao.updateMerchant(t.id, reparsed.merchant)
                    }
                    if (t.accountSuffix.isNullOrBlank() && !reparsed.accountSuffix.isNullOrBlank()) {
                        dao.updateAccountSuffix(t.id, reparsed.accountSuffix)
                    }
                }
            }
        }
        if (purgeIds.isNotEmpty()) dao.purgeSmsByIds(purgeIds)
        if (upgradeCardIds.isNotEmpty()) dao.updateCreditCardMany(upgradeCardIds, true)

        val current = dao.getAll()
        current.forEach { t ->
            if (t.paymentMode == null && t.source != TransactionSource.MANUAL) {
                com.smartspend.ai.domain.PaymentModes.infer(t)?.let { dao.updatePaymentMode(t.id, it) }
            }
        }
        val withModes = dao.getAll()
        val transfers = com.smartspend.ai.domain.TransferDetector.detect(withModes)
        val auto = withModes.filter { !it.transferManual }
        val turnOn = auto.filter { !it.isTransfer && it.id in transfers }.map { it.id }
        val turnOff = auto.filter { it.isTransfer && it.id !in transfers }.map { it.id }
        if (turnOn.isNotEmpty()) dao.updateTransfer(turnOn, isTransfer = true, manual = false)
        if (turnOff.isNotEmpty()) dao.updateTransfer(turnOff, isTransfer = false, manual = false)
    }

    suspend fun setTransfer(ids: List<Long>, isTransfer: Boolean) = dao.updateTransfer(ids, isTransfer, manual = true)
    suspend fun setPaymentMode(id: Long, mode: PaymentMode?) = dao.updatePaymentMode(id, mode)
    suspend fun setCategoryMany(ids: List<Long>, category: Category, customCategory: String?, type: TransactionType) =
        dao.updateCategoryMany(ids, category, customCategory, type)

    suspend fun renameCustomCategory(oldName: String, newName: String) {
        dao.renameCustomCategory(oldName, newName)
        planning.renameCustomCategory(oldName, newName)
        money.renameScheduledCustomCategory(oldName, newName)
        money.renameTemplateCustomCategory(oldName, newName)
    }

    suspend fun clearCustomCategory(name: String) {
        dao.clearCustomCategory(name)
        planning.clearCustomCategory(name)
        money.clearScheduledCustomCategory(name)
        money.clearTemplateCustomCategory(name)
    }

    suspend fun renameTag(oldTag: String, newTag: String) {
        dao.getAll().forEach { t ->
            val tags = t.tags?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: return@forEach
            if (oldTag in tags) {
                val updated = tags.map { if (it == oldTag) newTag else it }.distinct().joinToString(",").ifBlank { null }
                dao.updateTags(t.id, updated)
            }
        }
    }

    suspend fun deleteTag(tag: String) {
        dao.getAll().forEach { t ->
            val tags = t.tags?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: return@forEach
            if (tag in tags) {
                val updated = tags.filter { it != tag }.joinToString(",").ifBlank { null }
                dao.updateTags(t.id, updated)
            }
        }
    }
    suspend fun getByIds(ids: List<Long>) = dao.getByIds(ids)
    /** Puts rows back (undo / backup restore) and forgets that they were deleted. */
    suspend fun restoreAll(txns: List<Transaction>): List<Long> {
        if (txns.isNotEmpty()) deleted.forget(txns.map { it.fingerprint })
        return dao.insertAll(txns)
    }

    /**
     * Deletes rows. Ones that came from SMS or a statement are remembered so a rescan or
     * re-import doesn't add them again. Hand-entered rows have nothing to come back from.
     */
    suspend fun deleteMany(ids: List<Long>) {
        val rows = dao.getByIds(ids)
        val remember = rows.filter { it.source != TransactionSource.MANUAL }.map { it.toDeleted() }
        if (remember.isNotEmpty()) deleted.insertAll(remember)
        dao.deleteMany(ids)
    }

    suspend fun deletedIndex() = DeletedIndex(deleted.getAll())
    suspend fun deleteSampleData() = dao.deleteByFingerprintPrefix(com.smartspend.ai.ui.model.SAMPLE_PREFIX + "%")

    /**
     * Re-runs the categorizer on auto-imported rows that are still in a catch-all bucket
     * (Other / Transfer) or in a broad bucket that now has a finer one (Travel → Fuel,
     * Bills → Rent, ...). Rows whose merchant has a rule the user taught are left alone.
     */
    suspend fun recategorize(): Int {
        val rulesByKey = planning.getRules().associateBy { it.merchantKey }
        var changed = 0
        dao.getAll().forEach { t ->
            if (t.source == TransactionSource.MANUAL || t.customCategory != null || t.type != TransactionType.DEBIT) return@forEach
            val key = ruleKeyFor(t.merchant, t.rawBody)
            val rule = key?.let { rulesByKey[it] }
            if (rule != null) {
                val compatible = (rule.type == null || rule.type == t.type) &&
                    !(rule.type == null && t.type == TransactionType.DEBIT && (rule.category == Category.INCOME || rule.category == Category.REFUND))
                if (compatible && (t.category == Category.OTHER || t.category == Category.TRANSFER) &&
                    (t.category != rule.category || t.customCategory != rule.customCategory)
                ) {
                    dao.updateCategory(t.id, rule.category, rule.customCategory, t.type)
                    changed++
                }
                return@forEach
            }
            // Tidy names saved by older versions ("Meesho Payu" -> "Meesho", "Decathlonsports" -> "Decathlon")
            if (t.source == TransactionSource.SMS) {
                com.smartspend.ai.sms.Categorizer.brandOf(t.merchant)?.takeIf { it != t.merchant }?.let { dao.updateMerchant(t.id, it) }
            }
            val fresh = com.smartspend.ai.sms.Categorizer.classify(t.merchant, t.rawBody.orEmpty(), t.type)
            val recoverMisclassifiedCard = t.isCreditCard && !t.isTransfer && t.category == Category.TRANSFER && fresh != Category.TRANSFER
            if (fresh != t.category && (com.smartspend.ai.sms.Categorizer.mayReplace(t.category, fresh) || recoverMisclassifiedCard)) {
                dao.updateCategory(t.id, fresh, null, t.type); changed++
            }
        }
        return changed
    }

    suspend fun save(transaction: Transaction) = dao.insert(transaction)
    suspend fun deleteAllSmsTransactions() = dao.deleteAllSmsTransactions()
    suspend fun purgeMandateSms() = dao.purgeMandateSms()
    suspend fun getAllSmsFingerprints() = dao.getAllSmsFingerprints()
    suspend fun getAllSmsRefIds() = dao.getAllSmsRefIds()
    suspend fun getAll() = dao.getAll()
    suspend fun updateSmsMetadata(fingerprint: String, rawBody: String?, refId: String?) =
        dao.updateSmsMetadata(fingerprint, rawBody, refId)
    suspend fun updateCategory(id: Long, category: Category, customCategory: String? = null, type: TransactionType) = dao.updateCategory(id, category, customCategory, type)
    suspend fun updateNotes(id: Long, notes: String?) = dao.updateNotes(id, notes)
    suspend fun updateTags(id: Long, tags: String?) = dao.updateTags(id, tags)
    suspend fun updateSplitInfo(id: Long, splitInfo: String?) = dao.updateSplitInfo(id, splitInfo)
    suspend fun getById(id: Long) = dao.getById(id)
    suspend fun delete(id: Long) = dao.delete(id)
}
