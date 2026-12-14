package com.smartspend.ai.ui.model

import com.smartspend.ai.i18n.tr

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.SplitEntry
import com.smartspend.ai.data.parseSplitInfo
import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.AccountsAnalyzer
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.domain.yearMonth
import com.smartspend.ai.ui.components.label
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

enum class MainTab { TRANSACTIONS, ANALYTICS, PLAN, SPLITS }

enum class SortOrder(private val english: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), HIGHEST("Highest amount"), LOWEST("Lowest amount");
    val label: String get() = tr(english)
}

/** Extra filters from the filter sheet. Empty sets mean "any". */
data class AdvancedFilter(
    val fromDate: java.time.LocalDate? = null,
    val toDate: java.time.LocalDate? = null,
    val tags: Set<String> = emptySet(),
    val accounts: Set<String> = emptySet(),          // AccountSummary.key values
    val paymentModes: Set<PaymentMode> = emptySet(),
    val minPaise: Long? = null,
    val maxPaise: Long? = null,
    val sort: SortOrder = SortOrder.NEWEST,
    val showTransfers: Boolean = true
) {
    val hasDateRange: Boolean get() = fromDate != null || toDate != null
    val activeCount: Int get() = listOf(
        hasDateRange, tags.isNotEmpty(), accounts.isNotEmpty(), paymentModes.isNotEmpty(),
        minPaise != null || maxPaise != null, sort != SortOrder.NEWEST, !showTransfers
    ).count { it }
}

data class SpendUiState(
    val transactions: List<Transaction> = emptyList(),
    val selectedMonth: YearMonth? = BillingCycle.current(), // null = All Time
    val searchQuery: String = "",
    val selectedCategory: Category? = null,
    val highlightedCategory: Category? = null, // for interactive pie chart focus
    val importStatus: ImportStatus = ImportStatus.Idle,
    val isDarkMode: Boolean? = null,
    val selectedTransaction: Transaction? = null,
    val currentTab: MainTab = MainTab.TRANSACTIONS,
    val budgets: List<com.smartspend.ai.data.Budget> = emptyList(),
    val goals: List<com.smartspend.ai.data.Goal> = emptyList(),
    val cardBills: List<com.smartspend.ai.data.CardBill> = emptyList(),
    val advancedFilter: AdvancedFilter = AdvancedFilter(),
    val selectedIds: Set<Long> = emptySet(),
    val undoCount: Int = 0, // > 0 while a delete can still be undone
    val cycleStartDay: Int = 1,
    val scheduled: List<com.smartspend.ai.data.ScheduledTxn> = emptyList(),
    val ious: List<com.smartspend.ai.data.Iou> = emptyList(),
    val loans: List<com.smartspend.ai.data.Loan> = emptyList(),
    val assets: List<com.smartspend.ai.data.Asset> = emptyList(),
    val templates: List<com.smartspend.ai.data.QuickTemplate> = emptyList(),
    val overallBudgetPaise: Long? = null,
    val budgetRollover: Boolean = false,
    val loaded: Boolean = false   // false until the database has answered once (shows placeholders)
) {
    /** Sample transactions added from the empty screen are tagged with this fingerprint prefix. */
    val hasSampleData: Boolean get() = transactions.any { it.fingerprint.startsWith(SAMPLE_PREFIX) }

    val isSelecting: Boolean get() = selectedIds.isNotEmpty()

    /** refund id → purchase id. A linked refund lowers that purchase's spending instead of counting as income. */
    val refundLinks: Map<Long, Long> by lazy { com.smartspend.ai.domain.RefundLinker.link(transactions) }
    private val purchaseCategory: Map<Long, Category> by lazy {
        val ids = refundLinks.values.toSet()
        transactions.filter { it.id in ids }.associate { it.id to it.category }
    }
    /** Linked refunds in the month on screen, as (purchase category, amount). */
    private val monthRefunds: List<Pair<Category, Long>>
        get() = monthTransactions.mapNotNull { t -> refundLinks[t.id]?.let { pid -> purchaseCategory[pid]?.let { it to t.amountPaise } } }

    /** Plain-words search ("food over 500 last month"), or null when the search box is plain text. */
    val smartFilter: com.smartspend.ai.domain.SmartFilter? by lazy {
        if (searchQuery.isBlank()) null
        else com.smartspend.ai.domain.SmartSearch.parse(searchQuery, transactions).takeIf { it.isStructured }
    }

    val availableMonths: List<YearMonth>
        get() {
            val months = transactions.map { it.yearMonth() }.distinct().toMutableList()
            val current = BillingCycle.current()
            if (!months.contains(current)) months.add(0, current)
            return months.sortedDescending()
        }

    val monthTransactions: List<Transaction>
        get() {
            val month = selectedMonth ?: return transactions
            return transactions.filter { it.yearMonth() == month }
        }

    /** The activity list: month (or the filter's date range), search, category and the filter sheet. */
    val filteredTransactions: List<Transaction>
        get() {
            val f = advancedFilter
            val zone = ZoneId.systemDefault()
            val smart = smartFilter
            val base = if (f.hasDateRange || smart?.from != null) transactions else monthTransactions
            val accountKeys = if (f.accounts.isEmpty()) emptyMap() else
                transactions.associate { it.id to AccountsAnalyzer.keyOf(it) }
            val list = base.filter { t ->
                val textQuery = smart?.leftoverText ?: searchQuery
                val matchesSmart = smart?.matches(t, zone) ?: true
                val matchesQuery = if (textQuery.isBlank()) true else {
                    val query = textQuery.trim().lowercase()
                    (t.merchant?.lowercase()?.contains(query) == true) ||
                            t.category.name.lowercase().contains(query) ||
                            t.category.label().lowercase().contains(query) ||
                            (t.customCategory?.lowercase()?.contains(query) == true) ||
                            (t.notes?.lowercase()?.contains(query) == true) ||
                            (t.sender?.lowercase()?.contains(query) == true)
                }
                val matchesCategory = (selectedCategory == null || t.category == selectedCategory) &&
                        (highlightedCategory == null || t.category == highlightedCategory)
                val date = Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate()
                val matchesDate = (f.fromDate == null || !date.isBefore(f.fromDate)) && (f.toDate == null || !date.isAfter(f.toDate))
                val tags = t.tags?.split(",")?.map { it.trim() }.orEmpty()
                val matchesTags = f.tags.isEmpty() || tags.any { it in f.tags }
                val matchesAccount = f.accounts.isEmpty() || accountKeys[t.id] in f.accounts
                val matchesMode = f.paymentModes.isEmpty() || t.paymentMode in f.paymentModes
                val matchesAmount = (f.minPaise == null || t.amountPaise >= f.minPaise) && (f.maxPaise == null || t.amountPaise <= f.maxPaise)
                val matchesTransfer = f.showTransfers || !t.isTransfer
                matchesSmart && matchesQuery && matchesCategory && matchesDate && matchesTags && matchesAccount && matchesMode && matchesAmount && matchesTransfer
            }
            return when (f.sort) {
                SortOrder.NEWEST -> list.sortedByDescending { it.occurredAt }
                SortOrder.OLDEST -> list.sortedBy { it.occurredAt }
                SortOrder.HIGHEST -> list.sortedByDescending { it.amountPaise }
                SortOrder.LOWEST -> list.sortedBy { it.amountPaise }
            }
        }

    val expenses: List<Transaction>
        get() = filteredTransactions.filter { it.isSpend }

    val income: List<Transaction>
        get() = filteredTransactions.filter { it.isIncome }

    /** Spending, including credit card spends. Card bill payments and other self-transfers are excluded, so nothing is counted twice. */
    val spentPaise: Long
        get() = (monthTransactions.filter { it.isSpend }.sumOf { it.ownSharePaise() } - monthRefunds.sumOf { it.second }).coerceAtLeast(0)

    val earnedPaise: Long
        get() = monthTransactions.filter { it.isIncome && !it.isCreditCard && it.id !in refundLinks }.sumOf { it.ownSharePaise() }

    val balancePaise: Long
        get() = earnedPaise - spentPaise

    val totalCategorizedSpend: Long
        get() = spentPaise

    val spendingByCategory: List<Pair<Category, Long>>
        get() {
            val back = monthRefunds.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
            return monthTransactions.filter { it.isSpend }
                .groupBy { it.category }
                .mapValues { entry -> (entry.value.sumOf { it.ownSharePaise() } - (back[entry.key] ?: 0L)).coerceAtLeast(0) }
                .filterValues { it > 0 }
                .toList()
                .sortedByDescending { it.second }
        }
}

const val SAMPLE_PREFIX = "sample|"
