package com.smartspend.ai.data

class TransactionRepository(private val dao: TransactionDao, val planning: PlanningDao) {
    val transactions = dao.observeAll()
    val budgets = planning.observeBudgets()
    val goals = planning.observeGoals()
    val cardBills = planning.observeCardBills()

    companion object {
        fun from(context: android.content.Context): TransactionRepository {
            val db = SmartSpendDatabase.get(context)
            return TransactionRepository(db.transactions(), db.planning())
        }
    }

    /** Applies a learned merchant rule (if any) before saving an auto-detected transaction. */
    suspend fun applyMerchantRule(txn: Transaction): Transaction {
        val key = merchantKey(txn.merchant) ?: return txn
        val rule = planning.getRule(key) ?: return txn
        return txn.copy(category = rule.category, customCategory = rule.customCategory)
    }
    suspend fun learnMerchantRule(merchant: String?, category: Category, customCategory: String?) {
        val key = merchantKey(merchant) ?: return
        planning.upsertRule(MerchantRule(key, category, customCategory))
    }
    suspend fun updateReceipt(id: Long, path: String?) = dao.updateReceipt(id, path)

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
