package com.smartspend.ai.domain

import com.smartspend.ai.data.Budget
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.parseSplitInfo
import com.smartspend.ai.data.SplitEntry
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.abs

/** Your own share of a transaction (total minus what friends owe you). */
fun Transaction.ownSharePaise(): Long =
    amountPaise - parseSplitInfo(splitInfo).sumOf { it.amountPaise }

/** The user's month (billing cycle) this transaction falls in. See [BillingCycle]. */
fun Transaction.yearMonth(zone: ZoneId = ZoneId.systemDefault()): YearMonth =
    BillingCycle.cycleOf(occurredAt, zone)

// ─── Budgets ────────────────────────────────────────────────────────────────

data class BudgetStatus(val category: Category, val limitPaise: Long, val spentPaise: Long) {
    val fraction: Float get() = if (limitPaise <= 0) 0f else spentPaise.toFloat() / limitPaise
    val remainingPaise: Long get() = limitPaise - spentPaise
}

object BudgetMath {
    fun spendByCategory(txns: List<Transaction>, month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): Map<Category, Long> =
        txns.filter { it.isSpend && it.yearMonth(zone) == month }
            .groupBy { it.category }
            .mapValues { (_, list) -> list.sumOf { it.ownSharePaise() } }

    fun statuses(budgets: List<Budget>, txns: List<Transaction>, month: YearMonth, zone: ZoneId = ZoneId.systemDefault()): List<BudgetStatus> {
        val spend = spendByCategory(txns, month, zone)
        return budgets.map { BudgetStatus(it.category, it.limitPaise, spend[it.category] ?: 0L) }
            .sortedByDescending { it.fraction }
    }

    /** Alert thresholds (80 / 100 %) that have been crossed. */
    fun crossedThresholds(status: BudgetStatus): List<Int> =
        listOf(80, 100).filter { status.limitPaise > 0 && status.spentPaise * 100 >= status.limitPaise * it }
}

// ─── Recurring payments / subscriptions ─────────────────────────────────────

data class RecurringPayment(
    val merchant: String,
    val category: Category,
    val typicalAmountPaise: Long,
    val intervalDays: Int,
    val lastPaidAt: Long,
    val nextExpectedAt: Long,
    val occurrences: Int
) {
    val frequencyLabel: String get() = when (intervalDays) {
        in 6..8 -> com.smartspend.ai.i18n.tr("Weekly")
        in 13..16 -> com.smartspend.ai.i18n.tr("Every 2 weeks")
        in 26..35 -> com.smartspend.ai.i18n.tr("Monthly")
        in 85..95 -> com.smartspend.ai.i18n.tr("Quarterly")
        in 350..380 -> com.smartspend.ai.i18n.tr("Yearly")
        else -> com.smartspend.ai.i18n.tr("Every %1\$s days", intervalDays)
    }
}

object RecurringDetector {
    private const val DAY = 86_400_000L
    private val allowedCycles = listOf(7, 14, 30, 91, 365)

    fun detect(txns: List<Transaction>, now: Long = System.currentTimeMillis()): List<RecurringPayment> {
        return txns.asSequence()
            .filter { it.isSpend && !it.merchant.isNullOrBlank() }
            .groupBy { it.merchant!!.trim().lowercase() }
            .mapNotNull { (_, group) -> analyse(group.sortedBy { it.occurredAt }, now) }
            .sortedBy { it.nextExpectedAt }
    }

    private fun analyse(sorted: List<Transaction>, now: Long): RecurringPayment? {
        if (sorted.size < 2) return null
        // Collapse same-day duplicates (e.g. a bank SMS and a UPI app SMS)
        val items = sorted.distinctBy { it.occurredAt / DAY }
        if (items.size < 2) return null

        val gaps = items.zipWithNext { a, b -> ((b.occurredAt - a.occurredAt) / DAY).toInt() }
        val medianGap = gaps.sorted()[gaps.size / 2]
        val cycle = allowedCycles.firstOrNull { abs(it - medianGap) <= maxOf(2, it / 10) } ?: return null
        // Most gaps must match the cycle
        val matching = gaps.count { abs(it - cycle) <= maxOf(3, cycle / 8) }
        if (matching < maxOf(1, (gaps.size * 0.6).toInt())) return null
        // Two payments only count for monthly+ cycles; weekly needs more evidence
        if (items.size == 2 && cycle < 30) return null

        // Amounts must be similar (within 15% of the median)
        val amounts = items.map { it.amountPaise }.sorted()
        val median = amounts[amounts.size / 2]
        if (items.count { abs(it.amountPaise - median) <= median * 15 / 100 } < (items.size * 0.7)) return null

        val last = items.last()
        val next = last.occurredAt + medianGap * DAY
        // Stale: missed more than two cycles → probably cancelled
        if (now - last.occurredAt > (medianGap * 2 + 5) * DAY) return null

        return RecurringPayment(
            merchant = last.merchant!!.trim(),
            category = last.category,
            typicalAmountPaise = median,
            intervalDays = medianGap,
            lastPaidAt = last.occurredAt,
            nextExpectedAt = next,
            occurrences = items.size
        )
    }
}

// ─── Accounts (grouped by bank + last 4 digits) ─────────────────────────────

data class AccountSummary(
    val key: String,
    val bank: String,
    val last4: String?,
    val isCard: Boolean,
    val balancePaise: Long?,
    val balanceAt: Long?,
    val spentPaise: Long,
    val receivedPaise: Long,
    val txnCount: Int
) {
    val label: String get() = buildString {
        append(bank)
        if (isCard) append(" Card")
        if (last4 != null) append(" ••").append(last4)
    }
}

object AccountsAnalyzer {
    private val bankNames = linkedMapOf(
        "HDFC" to "HDFC", "ICICI" to "ICICI", "SBI" to "SBI", "AXIS" to "Axis", "KOTAK" to "Kotak",
        "KMB" to "Kotak", "PNB" to "PNB", "BOB" to "Bank of Baroda", "BARODA" to "Bank of Baroda",
        "CANARA" to "Canara", "CANBNK" to "Canara", "UNION" to "Union Bank", "UBI" to "Union Bank",
        "IDFC" to "IDFC First", "INDUS" to "IndusInd", "YES" to "Yes Bank", "FEDERAL" to "Federal",
        "FED" to "Federal", "AUBANK" to "AU Bank", "RBL" to "RBL", "BOI" to "Bank of India",
        "IOB" to "IOB", "CENTRAL" to "Central Bank", "PAYTM" to "Paytm", "AMEX" to "Amex",
        "SCB" to "Standard Chartered", "CITI" to "Citi", "HSBC" to "HSBC", "JUPITER" to "Jupiter",
        "ONECARD" to "OneCard", "FI" to "Fi"
    )

    private val last4Regex = Regex(
        "(?:a/c|acct|account|card|ending|xx|\\*\\*)\\s*(?:no\\.?\\s*)?(?:ending\\s*(?:in|with)?\\s*)?[x*.\\s]*([0-9]{4})\\b",
        RegexOption.IGNORE_CASE
    )
    private val balanceRegex = Regex(
        "(?:avl\\.?\\s*bal(?:ance)?|avail(?:able)?\\.?\\s*bal(?:ance)?|available\\s+balance|a/c\\s*bal(?:ance)?|bal(?:ance)?\\s*(?:is)?\\s*[:\\-])" +
            "\\s*(?:is\\s*)?[:\\-]?\\s*(?:rs\\.?|inr|₹)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE
    )

    fun bankFromSender(sender: String?): String {
        if (sender.isNullOrBlank()) return "Other"
        val core = sender.substringAfter('-').uppercase().replace(Regex("[^A-Z]"), "")
        return bankNames.entries.firstOrNull { core.contains(it.key) }?.value
            ?: core.take(6).ifBlank { "Other" }
    }

    /** Same key as [AccountSummary.key] for the account this transaction belongs to. */
    fun keyOf(t: Transaction): String? {
        val suf = t.accountSuffix ?: t.rawBody?.let(::last4)
        if (t.sender == null && suf == null) return null
        return "${bankFromSender(t.sender)}|$suf|${t.isCreditCard}"
    }

    fun last4(body: String): String? = last4Regex.find(body)?.groupValues?.get(1)

    fun balance(body: String): Long? = balanceRegex.find(body)?.groupValues?.get(1)
        ?.replace(",", "")?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()

    fun summarize(txns: List<Transaction>): List<AccountSummary> {
        data class Acc(val bank: String, val last4: String?, val isCard: Boolean)
        return txns.filter { (it.sender != null && it.rawBody != null) || it.accountSuffix != null }
            .groupBy { Acc(bankFromSender(it.sender), it.accountSuffix ?: it.rawBody?.let(::last4), it.isCreditCard) }
            .map { (acc, list) ->
                val latestWithBalance = list.filter { !acc.isCard && it.rawBody != null }
                    .sortedByDescending { it.occurredAt }
                    .firstNotNullOfOrNull { t -> balance(t.rawBody!!)?.let { t.occurredAt to it } }
                AccountSummary(
                    key = "${acc.bank}|${acc.last4}|${acc.isCard}",
                    bank = acc.bank,
                    last4 = acc.last4,
                    isCard = acc.isCard,
                    balancePaise = latestWithBalance?.second,
                    balanceAt = latestWithBalance?.first,
                    spentPaise = list.filter { it.type == TransactionType.DEBIT && !it.isTransfer }.sumOf { it.ownSharePaise() },
                    receivedPaise = list.filter { it.type == TransactionType.CREDIT && !it.isTransfer }.sumOf { it.amountPaise },
                    txnCount = list.size
                )
            }
            .sortedByDescending { it.txnCount }
    }
}

/** Optional user-set labels for detected bank/card accounts, stored in spendix_prefs. */
object AccountNicknames {
    private const val PREF_KEY = "account_nicknames"

    fun load(context: android.content.Context): Map<String, String> = parse(
        context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE).getString(PREF_KEY, null)
    )

    fun save(context: android.content.Context, key: String, nickname: String?): Map<String, String> {
        val prefs = context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
        val map = load(context).toMutableMap()
        val clean = nickname?.trim()?.ifBlank { null }
        if (clean == null) map.remove(key) else map[key] = clean
        val obj = org.json.JSONObject()
        map.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(PREF_KEY, obj.toString()).apply()
        return map
    }

    fun parse(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val o = org.json.JSONObject(raw)
            buildMap { o.keys().forEach { k -> put(k, o.getString(k)) } }
        }.getOrDefault(emptyMap())
    }

    fun display(summary: AccountSummary, nicknames: Map<String, String>): String {
        val nick = nicknames[summary.key]?.takeIf { it.isNotBlank() } ?: return summary.label
        return summary.last4?.let { "$nick ••$it" } ?: nick
    }
}

// ─── Splits: who owes what ──────────────────────────────────────────────────

data class PersonBalance(val name: String, val owesYouPaise: Long, val youOwePaise: Long, val openItems: Int) {
    val netPaise: Long get() = owesYouPaise - youOwePaise
}

object SettleUp {
    fun balances(txns: List<Transaction>): List<PersonBalance> {
        val map = linkedMapOf<String, PersonBalance>()
        txns.forEach { t ->
            parseSplitInfo(t.splitInfo).filter { !it.settled }.forEach { s ->
                val k = SplitGroups.norm(s.name)
                val cur = map[k] ?: PersonBalance(s.name.trim(), 0, 0, 0)
                map[k] = if (t.type == TransactionType.DEBIT)
                    cur.copy(owesYouPaise = cur.owesYouPaise + s.amountPaise, openItems = cur.openItems + 1)
                else cur.copy(youOwePaise = cur.youOwePaise + s.amountPaise, openItems = cur.openItems + 1)
            }
        }
        return map.values.filter { it.netPaise != 0L || it.openItems > 0 }.sortedByDescending { abs(it.netPaise) }
    }
}

// ─── Split groups: the same people, split with again, stay together ─────────

/** One group = everyone a set of transactions was split with (e.g. "Rahul" or "Rahul, Priya"). */
data class SplitGroup(
    val key: String,
    val names: List<String>,
    /** Newest first. */
    val transactions: List<Transaction>,
    val owesYouPaise: Long,
    val youOwePaise: Long,
    val sharedTotalPaise: Long,
    val lastAt: Long,
) {
    val netPaise: Long get() = owesYouPaise - youOwePaise
    val openCount: Int get() = transactions.count { t -> parseSplitInfo(t.splitInfo).any { !it.settled } }
    val settled: Boolean get() = openCount == 0
}

object SplitGroups {
    /** How a name is compared: case, extra spaces and dots don't matter. */
    fun norm(name: String) = name.trim().lowercase().replace(Regex("[\\s.]+"), " ")

    fun keyOf(names: Collection<String>) = names.map(::norm).filter { it.isNotEmpty() }.distinct().sorted().joinToString("|")

    fun build(txns: List<Transaction>): List<SplitGroup> =
        txns.filter { !it.splitInfo.isNullOrBlank() }
            .mapNotNull { t -> parseSplitInfo(t.splitInfo).takeIf { it.isNotEmpty() }?.let { keyOf(it.map { e -> e.name }) to t } }
            .groupBy({ it.first }, { it.second })
            .map { (key, list) ->
                val sorted = list.sortedByDescending { it.occurredAt }
                var get = 0L; var owe = 0L; var shared = 0L
                sorted.forEach { t ->
                    parseSplitInfo(t.splitInfo).forEach { e ->
                        shared += e.amountPaise
                        if (!e.settled) { if (t.type == TransactionType.DEBIT) get += e.amountPaise else owe += e.amountPaise }
                    }
                }
                // Show names as they were written most recently
                val names = parseSplitInfo(sorted.first().splitInfo).map { it.name }.sortedBy { norm(it) }
                SplitGroup(key, names, sorted, get, owe, shared, sorted.first().occurredAt)
            }
            // Groups with money still open first, then most recent
            .sortedWith(compareBy<SplitGroup> { it.settled }.thenByDescending { it.lastAt })

    /**
     * Rewrites names to how they were already written before ("rahul " → "Rahul"),
     * so a new split with the same person lands in the same group.
     */
    fun canonicalize(entries: List<SplitEntry>, txns: List<Transaction>, exceptId: Long? = null): List<SplitEntry> {
        val known = HashMap<String, String>()
        txns.sortedBy { it.occurredAt }.forEach { t ->
            if (t.id != exceptId) parseSplitInfo(t.splitInfo).forEach { known.putIfAbsent(norm(it.name), it.name) }
        }
        val seen = HashSet<String>()
        return entries.mapNotNull { e ->
            val n = norm(e.name)
            if (n.isEmpty() || !seen.add(n)) null else e.copy(name = known[n] ?: e.name.trim())
        }
    }
}

// ─── Goals ──────────────────────────────────────────────────────────────────

object GoalMath {
    /** Monthly saving needed to hit the target by the deadline (null if no deadline). */
    fun monthlyNeeded(targetPaise: Long, savedPaise: Long, deadline: Long?, now: Long = System.currentTimeMillis()): Long? {
        deadline ?: return null
        val remaining = (targetPaise - savedPaise).coerceAtLeast(0)
        val zone = ZoneId.systemDefault()
        val months = java.time.temporal.ChronoUnit.MONTHS.between(
            YearMonth.from(Instant.ofEpochMilli(now).atZone(zone)),
            YearMonth.from(Instant.ofEpochMilli(deadline).atZone(zone))
        ).coerceAtLeast(1)
        return remaining / months
    }
}
