package com.smartspend.ai.ui.viewmodel

import com.smartspend.ai.i18n.tr

import android.content.Context
import android.provider.Telephony
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.smartspend.ai.data.*
import com.smartspend.ai.sms.CardBillParser
import com.smartspend.ai.sms.FinancialSmsParser
import com.smartspend.ai.work.Alerts
import com.smartspend.ai.ui.model.ImportStatus
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.model.AdvancedFilter
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.data.ScheduledTxn
import com.smartspend.ai.data.Iou
import com.smartspend.ai.data.Loan
import com.smartspend.ai.data.Asset
import com.smartspend.ai.data.QuickTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.time.YearMonth

import android.content.SharedPreferences

class SpendViewModel(
    private val repository: TransactionRepository,
    private val prefs: SharedPreferences,
    private val appContext: Context
) : ViewModel() {

    init {
        BillingCycle.load(appContext)
        viewModelScope.launch(Dispatchers.IO) { runCatching { com.smartspend.ai.work.ScheduledRunner.run(appContext) } }
        // Once per categorizer update: sort already-imported rows into the new, finer categories
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = appContext.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            if (prefs.getInt("categorizer_version", 0) < CATEGORIZER_VERSION) {
                runCatching { repository.recategorize() }
                prefs.edit().putInt("categorizer_version", CATEGORIZER_VERSION).apply()
            }
        }
    }
    private val _cycleStart = MutableStateFlow(BillingCycle.startDay)
    private val _selectedMonth = MutableStateFlow<YearMonth?>(BillingCycle.current())
    private val _advancedFilter = MutableStateFlow(AdvancedFilter())
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    /** Deleted rows kept in memory so the user can undo; receipt files are removed only once this is cleared. */
    private val _pendingUndo = MutableStateFlow<List<Transaction>>(emptyList())
    private val _overallBudget = MutableStateFlow(
        com.smartspend.ai.work.BudgetPrefs.base(appContext) to com.smartspend.ai.work.BudgetPrefs.rollover(appContext)
    )
    private val _extras = combine(_advancedFilter, _selectedIds, _pendingUndo, _cycleStart, _overallBudget) { f, sel, undo, cycle, ob ->
        Extras(f, sel, undo.size, cycle, ob.first, ob.second)
    }
    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow<Category?>(null)
    private val _highlightedCategory = MutableStateFlow<Category?>(null)
    private val _importStatus = MutableStateFlow<ImportStatus>(ImportStatus.Idle)
    private val _isDarkMode = MutableStateFlow<Boolean?>(if (prefs.contains("is_dark_mode")) prefs.getBoolean("is_dark_mode", false) else false)
    private val _selectedTransaction = MutableStateFlow<Transaction?>(null)

    private val _filterFlow = combine(
        _selectedMonth,
        _searchQuery,
        _selectedCategory,
        _highlightedCategory
    ) { month, query, cat, highlighted ->
        FilterState(month, query, cat, highlighted)
    }

    private val _currentTab = MutableStateFlow(com.smartspend.ai.ui.model.MainTab.TRANSACTIONS)
    private val _navState = combine(_selectedTransaction, _currentTab, _extras) { txn, tab, extras -> Triple(txn, tab, extras) }

    private val _money = combine(repository.scheduled, repository.ious, repository.loans, repository.assets, repository.templates) { s, i, l, a, t ->
        MoneyState(s, i, l, a, t)
    }
    private val _planning = combine(repository.budgets, repository.goals, repository.cardBills, _money) { b, g, c, m -> PlanningState(b, g, c, m) }

    val uiState: StateFlow<SpendUiState> = combine(
        combine(repository.transactions, _planning) { t, p -> t to p },
        _filterFlow,
        _importStatus,
        _isDarkMode,
        _navState
    ) { txnsAndPlanning, filters, status, isDark, nav ->
        val txns = txnsAndPlanning.first
        val planning = txnsAndPlanning.second
        val selectedTxn = nav.first
        val tab = nav.second
        val extras = nav.third
        val refreshedSelected = if (selectedTxn != null) {
            txns.find { it.id == selectedTxn.id } ?: selectedTxn
        } else null
        SpendUiState(
            transactions = txns,
            selectedMonth = filters.month,
            searchQuery = filters.query,
            selectedCategory = filters.category,
            highlightedCategory = filters.highlighted,
            importStatus = status,
            isDarkMode = isDark,
            selectedTransaction = refreshedSelected,
            currentTab = tab,
            budgets = planning.budgets,
            goals = planning.goals,
            cardBills = planning.cardBills,
            scheduled = planning.money.scheduled,
            ious = planning.money.ious,
            loans = planning.money.loans,
            assets = planning.money.assets,
            templates = planning.money.templates,
            overallBudgetPaise = extras.overallBudget,
            budgetRollover = extras.rollover,
            advancedFilter = extras.filter,
            selectedIds = extras.selected.filter { id -> txns.any { it.id == id } }.toSet(),
            undoCount = extras.undoCount,
            cycleStartDay = extras.cycleStart,
            loaded = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SpendUiState()
    )

    fun toggleTheme() {
        val currentIsDark = _isDarkMode.value ?: false
        val newDark = !currentIsDark
        _isDarkMode.value = newDark
        prefs.edit().putBoolean("is_dark_mode", newDark).apply()
    }

    fun selectPreviousMonth() {
        val current = _selectedMonth.value ?: BillingCycle.current()
        _selectedMonth.value = current.minusMonths(1)
        _highlightedCategory.value = null
    }

    fun selectNextMonth() {
        val current = _selectedMonth.value ?: return
        if (current < BillingCycle.current()) {
            _selectedMonth.value = current.plusMonths(1)
            _highlightedCategory.value = null
        }
    }

    fun selectCurrentMonth() {
        _selectedMonth.value = BillingCycle.current()
        _highlightedCategory.value = null
    }

    fun selectAllTime() {
        _selectedMonth.value = null
        _highlightedCategory.value = null
    }

    fun selectMonth(month: YearMonth?) {
        _selectedMonth.value = month
        _highlightedCategory.value = null
    }

    fun setSearchQuery(query: String) { _searchQuery.value = query }

    // ─── Pages opened over the tabs (subscriptions, year in review, tax, challenges, merchant) ───
    private val _pages = MutableStateFlow<List<com.smartspend.ai.ui.model.PageEntry>>(emptyList())
    val pages: StateFlow<List<com.smartspend.ai.ui.model.PageEntry>> = _pages

    fun openPage(page: com.smartspend.ai.ui.model.Page) { _pages.value = _pages.value + com.smartspend.ai.ui.model.PageEntry(page) }

    /** Opens a merchant page from a transaction's details; going back returns to that transaction. */
    fun openMerchantFrom(transaction: Transaction) {
        val name = transaction.merchant ?: return
        _pages.value = _pages.value + com.smartspend.ai.ui.model.PageEntry(com.smartspend.ai.ui.model.Page.Merchant(name), returnTo = transaction)
        _selectedTransaction.value = null
    }

    fun closePage() {
        val top = _pages.value.lastOrNull() ?: return
        _pages.value = _pages.value.dropLast(1)
        top.returnTo?.let { _selectedTransaction.value = it }
    }

    // ─── Sample data, for exploring the app before allowing SMS ───────────────
    fun loadSampleData() = viewModelScope.launch(Dispatchers.IO) {
        com.smartspend.ai.domain.SampleData.build(System.currentTimeMillis()).forEach { repository.save(it) }
        repository.reclassify()
        Alerts.onTransactionsChanged(appContext)
    }

    fun removeSampleData() = viewModelScope.launch(Dispatchers.IO) {
        repository.deleteSampleData()
        Alerts.onTransactionsChanged(appContext)
    }

    // ─── Challenges ───────────────────────────────────────────────────────────
    private val _challenges = MutableStateFlow(com.smartspend.ai.ui.model.ChallengeStore.active(appContext))
    val challenges: StateFlow<List<com.smartspend.ai.domain.Challenge>> = _challenges
    private val _badges = MutableStateFlow(com.smartspend.ai.ui.model.ChallengeStore.badges(appContext))
    val badges: StateFlow<List<com.smartspend.ai.ui.model.Badge>> = _badges

    fun startChallenge(c: com.smartspend.ai.domain.Challenge) {
        val list = _challenges.value.filter { it.type != c.type } + c
        com.smartspend.ai.ui.model.ChallengeStore.saveActive(appContext, list)
        _challenges.value = list
    }

    fun stopChallenge(c: com.smartspend.ai.domain.Challenge) {
        val list = _challenges.value - c
        com.smartspend.ai.ui.model.ChallengeStore.saveActive(appContext, list)
        _challenges.value = list
    }

    /** Moves finished challenges into badges (won or not). */
    fun settleChallenges(txns: List<Transaction>) {
        val today = java.time.LocalDate.now()
        val (done, still) = _challenges.value.partition { com.smartspend.ai.domain.Challenges.progress(it, txns, today).state != com.smartspend.ai.domain.ChallengeState.ACTIVE }
        if (done.isEmpty()) return
        done.forEach { c ->
            val won = com.smartspend.ai.domain.Challenges.progress(c, txns, today).state == com.smartspend.ai.domain.ChallengeState.WON
            com.smartspend.ai.ui.model.ChallengeStore.addBadge(appContext, com.smartspend.ai.ui.model.Badge(c.type, c.end, won))
        }
        com.smartspend.ai.ui.model.ChallengeStore.saveActive(appContext, still)
        _challenges.value = still
        _badges.value = com.smartspend.ai.ui.model.ChallengeStore.badges(appContext)
    }
    fun setSelectedCategory(category: Category?) { _selectedCategory.value = category }
    fun setHighlightedCategory(category: Category?) {
        _highlightedCategory.value = if (_highlightedCategory.value == category) null else category
    }


    fun setTab(tab: com.smartspend.ai.ui.model.MainTab) {
        _currentTab.value = tab
    }

    fun selectTransaction(transaction: Transaction?) {
        _selectedTransaction.value = transaction
    }

    // ─── Smart SMS Import ──────────────────────────────────────────────────────
    private var autoImportDone = false

    /** The automatic scan when the app opens: once per app launch, not every time the home screen reappears. */
    fun autoImportSms(context: Context) {
        if (autoImportDone) return
        autoImportDone = true
        importSms(context)
    }

    fun importSms(context: Context) {
        if (_importStatus.value is ImportStatus.Importing) return
        _importStatus.value = ImportStatus.Importing
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val prefs = context.getSharedPreferences("smartexpense_prefs", 0)

                // ── ONE-TIME CLEAN SLATE ─────────────────────────────────────
                // Every time we rewrote the parser the fingerprint formula changed,
                // causing every existing record to be re-inserted as a "new" transaction.
                // Solution: wipe all SMS transactions once per parser version so we start
                // with a clean DB, then let the new stable formula maintain dedup going forward.
                val PARSER_VERSION = "v8_acct_dedup"
                if (prefs.getString("parser_version", "") != PARSER_VERSION) {
                    repository.deleteAllSmsTransactions()   // wipe old data; fresh parse with fixed patterns
                    prefs.edit().putString("parser_version", PARSER_VERSION).apply()
                }

                // ── PURGE NON-TRANSACTION SMS FROM DB ───────────────────────
                // Runs every sync to remove any mandate/promo/NBFC-ledger entries
                // that may have been imported in a previous app version.
                repository.purgeMandateSms()

                // ── LOAD EXISTING KEYS ───────────────────────────────────────
                // After the wipe above these will be empty on first run, which is correct.
                // On subsequent syncs they hold already-saved transactions.
                val deletedIndex         = repository.deletedIndex()
                val existingRefIds       = repository.getAllSmsRefIds().toHashSet()
                val existingFingerprints = repository.getAllSmsFingerprints().toHashSet()

                // In-batch dedup sets — catches duplicates within the same sync run
                // (e.g. PhonePe SMS + Bank SMS for the same UPI payment)
                val batchRefIds       = mutableSetOf<String>()
                val batchFingerprints = mutableSetOf<String>()
                // Extra safety net: amount+type+minute key to catch remaining cross-sender dupes
                val batchAmtTypeMin   = mutableSetOf<String>()

                // Load existing amount+type+minute keys from DB (non-SMS / manual txns
                // don't need dedup, so limit to SMS source only)
                // We'll build it from existing SMS already in the DB
                // (after a fresh wipe this is empty; on re-syncs it prevents re-import)
                val smsRows = repository.getAll().filter { it.source == TransactionSource.SMS }
                // Rows that are missing the original message; only these need it filled in
                val needsBody = smsRows.filter { it.rawBody.isNullOrBlank() }.mapTo(HashSet()) { it.fingerprint }
                smsRows.forEach { txn ->
                    val tsMin = (txn.occurredAt / 60_000L) * 60_000L
                    batchAmtTypeMin.add("${txn.amountPaise}|${txn.type}|${tsMin}")
                    
                    // Re-calculate acctDayKey for existing txn from its raw body
                    val acctSuffix = FinancialSmsParser.extractAccountSuffix(txn.rawBody ?: "")
                    if (acctSuffix != null) {
                        val tsDay = (txn.occurredAt / 86_400_000L) * 86_400_000L
                        batchAmtTypeMin.add("${acctSuffix}|${txn.amountPaise}|${txn.type}|${tsDay}")
                    }
                }

                val rules = repository.planning.getRules().associateBy { it.merchantKey }
                var imported = 0
                val projection = arrayOf("address", "body", "date", "date_sent")
                context.contentResolver.query(
                    android.provider.Telephony.Sms.CONTENT_URI,
                    projection, null, null,
                    "date ASC"   // oldest first → earlier SMS wins dedup
                )?.use { cursor ->
                    val addrIdx     = cursor.getColumnIndexOrThrow("address")
                    val bodyIdx     = cursor.getColumnIndexOrThrow("body")
                    val dateIdx     = cursor.getColumnIndexOrThrow("date")
                    val dateSentIdx = cursor.getColumnIndexOrThrow("date_sent")

                    while (cursor.moveToNext()) {
                        val body    = cursor.getString(bodyIdx) ?: continue
                        val address = cursor.getString(addrIdx)
                        val date    = cursor.getLong(dateIdx)
                        val sent    = cursor.getLong(dateSentIdx)
                        val ts      = if (date > 0) date else if (sent > 0) sent else System.currentTimeMillis()

                        val bill = CardBillParser.parse(address, body, ts)
                        if (bill != null) {
                            repository.planning.insertCardBill(bill)
                            continue
                        }
                        val parsed = FinancialSmsParser.parse(address, body, ts) ?: continue
                        val txn = rules[merchantKey(parsed.merchant)]?.let {
                            parsed.copy(category = it.category, customCategory = it.customCategory)
                        } ?: parsed

                        // ── SKIP: the user deleted this one before ───────────
                        if (deletedIndex.matches(txn)) continue

                        // ── DEDUP CHECK 1: UPI Ref / UTR (strongest) ─────────
                        if (txn.refId != null &&
                            (txn.refId in existingRefIds || txn.refId in batchRefIds)) continue

                        // ── DEDUP CHECK 2: exact fingerprint match ───────────
                        if (txn.fingerprint in existingFingerprints ||
                            txn.fingerprint in batchFingerprints) {
                            if (needsBody.remove(txn.fingerprint)) repository.updateSmsMetadata(txn.fingerprint, txn.rawBody, txn.refId)
                            continue
                        }

                        // ── DEDUP CHECK 3: amount + type + minute window ──────
                        // Catches PhonePe/GPay SMS + Bank SMS for same UPI txn when
                        // the UPI ref extraction failed for one of them.
                        val tsMin = (ts / 60_000L) * 60_000L
                        val amtKey = "${txn.amountPaise}|${txn.type}|${tsMin}"
                        if (amtKey in batchAmtTypeMin) continue

                        // ── DEDUP CHECK 4: account suffix + amount + type + day ──────
                        // Catches NEFT/IMPS short notifications vs long notifications
                        // e.g. "A/c XX8925 credited Rs. 100" vs "Rs. 100 credited to A/c XX8925 Ref: UTR123"
                        val tsDay = (ts / 86_400_000L) * 86_400_000L
                        val acctSuffix = FinancialSmsParser.extractAccountSuffix(body)
                        val acctDayKeys = if (acctSuffix != null) {
                            listOf(
                                "${acctSuffix}|${txn.amountPaise}|${txn.type}|${tsDay}",
                                "${acctSuffix}|${txn.amountPaise}|${txn.type}|${tsDay - 86_400_000L}",
                                "${acctSuffix}|${txn.amountPaise}|${txn.type}|${tsDay + 86_400_000L}"
                            )
                        } else emptyList()
                        if (acctDayKeys.any { it in batchAmtTypeMin }) continue

                        // ── NEW TRANSACTION: insert ──────────────────────────
                        if (repository.save(txn) != -1L) {
                            imported++
                            txn.refId?.let {
                                batchRefIds.add(it)
                                existingRefIds.add(it)
                            }
                            batchFingerprints.add(txn.fingerprint)
                            existingFingerprints.add(txn.fingerprint)
                            batchAmtTypeMin.add(amtKey)
                            if (acctDayKeys.isNotEmpty()) batchAmtTypeMin.add(acctDayKeys[0])
                        }
                    }
                }
                repository.recategorize()
                repository.reclassify()
                _importStatus.value = ImportStatus.Complete(imported)
                Alerts.onTransactionsChanged(appContext)
                Alerts.checkBills(appContext)
            } catch (_: SecurityException) {
                _importStatus.value = ImportStatus.Failed(tr("SMS permission is needed."))
            } catch (e: kotlinx.coroutines.CancellationException) {
                _importStatus.value = ImportStatus.Idle
                throw e
            } catch (_: Throwable) {
                _importStatus.value = ImportStatus.Failed(tr("Import failed. Please try again."))
            } finally {
                // Never leave the "Importing…" card up
                if (_importStatus.value is ImportStatus.Importing) _importStatus.value = ImportStatus.Idle
            }
        }
    }

    fun setPermissionDenied() {
        _importStatus.value = ImportStatus.Failed(tr("SMS permission was not granted. You can enable it later in Settings."))
    }

    /**
     * Adds a manual transaction. [amount] is in [currency]; for a foreign currency,
     * [inrPerUnit] converts it to rupees and the original amount is kept for display.
     */
    fun addManual(
        amount: String,
        type: TransactionType,
        category: Category,
        merchant: String,
        customCategory: String? = null,
        currency: String = "INR",
        inrPerUnit: String? = null,
        occurredAt: Long = System.currentTimeMillis(),
        paymentMode: PaymentMode = PaymentMode.CASH
    ) {
        val original = amount.trim().replace(",", "").toBigDecimalOrNull() ?: return
        if (original.signum() <= 0) return
        val isForeign = currency != "INR"
        val rate = if (isForeign) inrPerUnit?.trim()?.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return else java.math.BigDecimal.ONE
        val paise = original.multiply(rate).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
        if (isForeign) prefs.edit().putString("fx_rate_$currency", rate.toPlainString()).apply()
        viewModelScope.launch(Dispatchers.IO) {
            repository.addManual(
                amountPaise = paise, type = type, category = category, merchant = merchant,
                customCategory = customCategory, paymentMode = paymentMode, occurredAt = occurredAt,
                originalCurrency = if (isForeign) currency else null,
                originalAmountMinor = if (isForeign) original.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong() else null
            )
            Alerts.onTransactionsChanged(appContext)
        }
    }

    fun lastFxRate(currency: String): String? = prefs.getString("fx_rate_$currency", null)

    fun changeCategory(id: Long, category: Category, customCategory: String? = null, newType: com.smartspend.ai.data.TransactionType? = null) = viewModelScope.launch(Dispatchers.IO) {
        if (newType != null) {
            repository.updateCategory(id, category, customCategory, newType)
        } else {
            val fallbackType = if (category == Category.INCOME || category == Category.REFUND) com.smartspend.ai.data.TransactionType.CREDIT else com.smartspend.ai.data.TransactionType.DEBIT
            repository.updateCategory(id, category, customCategory, fallbackType)
        }
        // Merchant learning: future SMS from this merchant get the same category, and so do the earlier ones
        repository.getById(id)?.let { t ->
            repository.learnMerchantRule(t.merchant, category, customCategory)
            val moved = repository.applyCategoryToMerchant(t.id, t.merchant, category, customCategory)
            if (moved > 0) kotlinx.coroutines.withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(appContext, tr("Also moved %1\$s other %2\$s payments", moved, t.merchant ?: ""), android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        Alerts.onTransactionsChanged(appContext)
    }

    fun saveNotes(id: Long, notes: String?) = viewModelScope.launch(Dispatchers.IO) {
        repository.updateNotes(id, notes?.trim()?.ifBlank { null })
    }

    fun saveTags(id: Long, tags: List<String>) = viewModelScope.launch(Dispatchers.IO) {
        val tagsStr = tags.filter { it.isNotBlank() }.joinToString(",").ifBlank { null }
        repository.updateTags(id, tagsStr)
    }

    fun saveSplitInfo(id: Long, splitInfo: String?) = viewModelScope.launch(Dispatchers.IO) {
        // Same person written differently ("rahul", "Rahul ") joins the existing group
        val clean = splitInfo?.let {
            val all = repository.getAll()
            encodeSplitInfo(com.smartspend.ai.domain.SplitGroups.canonicalize(parseSplitInfo(it), all, exceptId = id))
        }?.takeIf { it.isNotBlank() }
        repository.updateSplitInfo(id, clean)
    }

    // ─── Budgets / goals / bills ──────────────────────────────────────────────
    fun setBudget(category: Category, amountRupees: String) = viewModelScope.launch(Dispatchers.IO) {
        val paise = amountRupees.trim().replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: return@launch
        if (paise <= 0) repository.planning.deleteBudget(category)
        else repository.planning.upsertBudget(Budget(category, paise))
        Alerts.checkBudgets(appContext)
    }
    fun removeBudget(category: Category) = viewModelScope.launch(Dispatchers.IO) { repository.planning.deleteBudget(category) }

    fun saveGoal(goal: Goal) = viewModelScope.launch(Dispatchers.IO) { repository.planning.upsertGoal(goal) }
    fun addToGoal(goal: Goal, amountRupees: String) = viewModelScope.launch(Dispatchers.IO) {
        val paise = amountRupees.trim().replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: return@launch
        repository.planning.upsertGoal(goal.copy(savedPaise = (goal.savedPaise + paise).coerceAtLeast(0)))
    }
    fun deleteGoal(id: Long) = viewModelScope.launch(Dispatchers.IO) { repository.planning.deleteGoal(id) }

    // ─── Overall budget ───────────────────────────────────────────────────────
    fun setOverallBudget(rupees: String?, rollover: Boolean) {
        val paise = rupees?.trim()?.replace(",", "")?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }
        com.smartspend.ai.work.BudgetPrefs.set(appContext, paise, rollover)
        _overallBudget.value = paise to rollover
        viewModelScope.launch(Dispatchers.IO) { Alerts.checkBudgets(appContext) }
    }

    // ─── Scheduled entries ────────────────────────────────────────────────────
    fun saveScheduled(s: ScheduledTxn) = viewModelScope.launch(Dispatchers.IO) {
        repository.money.upsertScheduled(s)
        com.smartspend.ai.work.ScheduledRunner.run(appContext)
    }
    fun deleteScheduled(id: Long) = viewModelScope.launch(Dispatchers.IO) { repository.money.deleteScheduled(id) }

    // ─── IOUs ─────────────────────────────────────────────────────────────────
    fun saveIou(i: Iou) = viewModelScope.launch(Dispatchers.IO) { repository.money.upsertIou(i) }
    fun repayIou(i: Iou, rupees: String) = viewModelScope.launch(Dispatchers.IO) {
        val paise = rupees.trim().replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: return@launch
        repository.money.upsertIou(i.copy(repaidPaise = (i.repaidPaise + paise).coerceIn(0, i.amountPaise)))
    }
    fun deleteIou(id: Long) = viewModelScope.launch(Dispatchers.IO) { repository.money.deleteIou(id) }

    // ─── Loans, assets ────────────────────────────────────────────────────────
    fun saveLoan(l: Loan) = viewModelScope.launch(Dispatchers.IO) { repository.money.upsertLoan(l) }
    fun deleteLoan(id: Long) = viewModelScope.launch(Dispatchers.IO) { repository.money.deleteLoan(id) }
    fun saveAsset(a: Asset) = viewModelScope.launch(Dispatchers.IO) { repository.money.upsertAsset(a.copy(updatedAt = System.currentTimeMillis())) }
    fun deleteAsset(id: Long) = viewModelScope.launch(Dispatchers.IO) { repository.money.deleteAsset(id) }

    // ─── Quick-add templates ──────────────────────────────────────────────────
    fun saveTemplate(t: QuickTemplate) = viewModelScope.launch(Dispatchers.IO) {
        repository.money.upsertTemplate(t)
        com.smartspend.ai.widget.SpendWidgetProvider.refresh(appContext)
    }
    fun deleteTemplate(id: Long) = viewModelScope.launch(Dispatchers.IO) {
        repository.money.deleteTemplate(id)
        com.smartspend.ai.widget.SpendWidgetProvider.refresh(appContext)
    }
    /** Adds the template's transaction right now. */
    fun useTemplate(t: QuickTemplate) = viewModelScope.launch(Dispatchers.IO) {
        repository.addTemplateEntry(t)
        Alerts.onTransactionsChanged(appContext)
    }

    fun setCardBillPaid(id: Long, paid: Boolean) = viewModelScope.launch(Dispatchers.IO) { repository.planning.setCardBillPaid(id, paid) }
    fun deleteCardBill(id: Long) = viewModelScope.launch(Dispatchers.IO) { repository.planning.deleteCardBill(id) }

    // ─── Settle up ────────────────────────────────────────────────────────────
    fun setSplitSettled(txn: Transaction, name: String, settled: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        val updated = parseSplitInfo(txn.splitInfo).map { if (it.name == name) it.copy(settled = settled) else it }
        repository.updateSplitInfo(txn.id, encodeSplitInfo(updated))
    }
    /** Marks every open split in a group (same set of people) as settled. */
    fun settleGroup(key: String) = viewModelScope.launch(Dispatchers.IO) {
        repository.getAll().forEach { t ->
            val entries = parseSplitInfo(t.splitInfo)
            if (entries.isEmpty() || entries.none { !it.settled }) return@forEach
            if (com.smartspend.ai.domain.SplitGroups.keyOf(entries.map { it.name }) != key) return@forEach
            repository.updateSplitInfo(t.id, encodeSplitInfo(entries.map { it.copy(settled = true) }))
        }
    }

    fun settleAllWith(name: String) = viewModelScope.launch(Dispatchers.IO) {
        val n = com.smartspend.ai.domain.SplitGroups.norm(name)
        fun same(e: com.smartspend.ai.data.SplitEntry) = com.smartspend.ai.domain.SplitGroups.norm(e.name) == n
        repository.getAll().filter { t -> parseSplitInfo(t.splitInfo).any { same(it) && !it.settled } }.forEach { t ->
            val updated = parseSplitInfo(t.splitInfo).map { if (same(it)) it.copy(settled = true) else it }
            repository.updateSplitInfo(t.id, encodeSplitInfo(updated))
        }
    }

    // ─── Receipts ─────────────────────────────────────────────────────────────
    fun attachReceipt(id: Long, source: android.net.Uri) = viewModelScope.launch(Dispatchers.IO) {
        val name = com.smartspend.ai.utils.ReceiptStore.save(appContext, id, source) ?: return@launch
        repository.updateReceipt(id, name)
    }
    fun removeReceipt(txn: Transaction) = viewModelScope.launch(Dispatchers.IO) {
        com.smartspend.ai.utils.ReceiptStore.delete(appContext, txn.receiptPath)
        repository.updateReceipt(txn.id, null)
    }

    fun delete(id: Long) = deleteMany(setOf(id))

    // ─── Month cycle ──────────────────────────────────────────────────────────
    fun setCycleStartDay(day: Int) {
        BillingCycle.save(appContext, day)
        _cycleStart.value = BillingCycle.startDay
        _selectedMonth.value = BillingCycle.current()
        viewModelScope.launch(Dispatchers.IO) { Alerts.onTransactionsChanged(appContext) }
    }

    // ─── Filter sheet ─────────────────────────────────────────────────────────
    fun setAdvancedFilter(filter: AdvancedFilter) { _advancedFilter.value = filter }
    fun clearAdvancedFilter() { _advancedFilter.value = AdvancedFilter() }

    // ─── Selection & bulk actions ─────────────────────────────────────────────
    fun toggleSelected(id: Long) {
        _selectedIds.value = _selectedIds.value.let { if (id in it) it - id else it + id }
    }
    fun selectAll(ids: Collection<Long>) { _selectedIds.value = ids.toSet() }
    fun clearSelection() { _selectedIds.value = emptySet() }

    fun bulkSetCategory(category: Category, customCategory: String?) = viewModelScope.launch(Dispatchers.IO) {
        val ids = _selectedIds.value.toList()
        if (ids.isEmpty()) return@launch
        repository.setCategoryMany(ids, category, customCategory)
        // Remember the choice per merchant, like a single edit does, so future imports follow it
        repository.getByIds(ids).mapNotNull { it.merchant }.distinct().forEach { repository.learnMerchantRule(it, category, customCategory) }
        _selectedIds.value = emptySet()
        Alerts.onTransactionsChanged(appContext)
    }

    fun bulkAddTag(tag: String) = viewModelScope.launch(Dispatchers.IO) {
        val clean = tag.trim().replace(",", " ").ifBlank { return@launch }
        repository.getByIds(_selectedIds.value.toList()).forEach { t ->
            val tags = t.tags?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
            if (clean !in tags) repository.updateTags(t.id, (tags + clean).joinToString(","))
        }
        _selectedIds.value = emptySet()
    }

    fun bulkSetTransfer(isTransfer: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        repository.setTransfer(_selectedIds.value.toList(), isTransfer)
        _selectedIds.value = emptySet()
        Alerts.onTransactionsChanged(appContext)
    }

    fun bulkDelete() = deleteMany(_selectedIds.value)

    /** Deletes now; the rows can be brought back with [undoDelete] until [finalizeDelete] runs. */
    fun deleteMany(ids: Set<Long>) = viewModelScope.launch(Dispatchers.IO) {
        if (ids.isEmpty()) return@launch
        finalizeDeleteNow()
        val rows = repository.getByIds(ids.toList())
        repository.deleteMany(rows.map { it.id })
        _pendingUndo.value = rows
        _selectedIds.value = _selectedIds.value - ids
        if (_selectedTransaction.value?.id?.let { it in ids } == true) _selectedTransaction.value = null
        Alerts.onTransactionsChanged(appContext)
    }

    fun undoDelete() = viewModelScope.launch(Dispatchers.IO) {
        val rows = _pendingUndo.value
        _pendingUndo.value = emptyList()
        if (rows.isNotEmpty()) {
            repository.restoreAll(rows)
            Alerts.onTransactionsChanged(appContext)
        }
    }

    fun finalizeDelete() = viewModelScope.launch(Dispatchers.IO) { finalizeDeleteNow() }

    private fun finalizeDeleteNow() {
        val rows = _pendingUndo.value
        _pendingUndo.value = emptyList()
        rows.forEach { com.smartspend.ai.utils.ReceiptStore.delete(appContext, it.receiptPath) }
    }

    override fun onCleared() {
        finalizeDeleteNow()
        super.onCleared()
    }

    // ─── Transfer / payment mode on one transaction ───────────────────────────
    fun setTransfer(id: Long, isTransfer: Boolean) = viewModelScope.launch(Dispatchers.IO) {
        repository.setTransfer(listOf(id), isTransfer)
        Alerts.onTransactionsChanged(appContext)
    }

    fun setPaymentMode(id: Long, mode: PaymentMode?) = viewModelScope.launch(Dispatchers.IO) {
        repository.setPaymentMode(id, mode)
        repository.reclassify()
        Alerts.onTransactionsChanged(appContext)
    }

    private fun hash(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray())
        .joinToString("") { "%02x".format(it) }

    private data class Extras(
        val filter: AdvancedFilter, val selected: Set<Long>, val undoCount: Int, val cycleStart: Int,
        val overallBudget: Long?, val rollover: Boolean
    )
    private data class MoneyState(
        val scheduled: List<ScheduledTxn>, val ious: List<Iou>, val loans: List<Loan>,
        val assets: List<Asset>, val templates: List<QuickTemplate>
    )
    private data class PlanningState(
        val budgets: List<com.smartspend.ai.data.Budget>, val goals: List<com.smartspend.ai.data.Goal>,
        val cardBills: List<com.smartspend.ai.data.CardBill>, val money: MoneyState
    )

    private data class FilterState(
        val month: YearMonth?,
        val query: String,
        val category: Category?,
        val highlighted: Category?
    )

    companion object {
        fun factory(repository: TransactionRepository, prefs: SharedPreferences, appContext: Context) = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SpendViewModel(repository, prefs, appContext.applicationContext) as T
        }
    }
}

private const val CATEGORIZER_VERSION = 3
