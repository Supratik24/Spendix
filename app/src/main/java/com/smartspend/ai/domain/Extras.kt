package com.smartspend.ai.domain

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToLong

private const val DAY = 86_400_000L
private fun Transaction.date(zone: ZoneId): LocalDate = Instant.ofEpochMilli(occurredAt).atZone(zone).toLocalDate()

private val merchantNoise = setOf("pvt", "ltd", "private", "limited", "india", "in", "pay", "payments", "the", "llp", "inc", "co", "com", "www", "online", "store", "retail", "services")
private fun merchantWords(name: String?): List<String> =
    name.orEmpty().lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 && it !in merchantNoise }

/** Merchant names reduced to their main word(s), so "AMAZON PAY INDIA" and "Amazon" meet. */
internal fun merchantRoot(name: String?): String? = merchantWords(name).take(2).joinToString(" ").takeIf { it.isNotBlank() }

/** Same shop: "Myntra" and "MYNTRA DESIGNS" match (one name starts the other), "Big Bazaar" and "Big Basket" don't. */
internal fun sameMerchant(a: String?, b: String?): Boolean {
    val x = merchantWords(a); val y = merchantWords(b)
    if (x.isEmpty() || y.isEmpty()) return false
    val (short, long) = if (x.size <= y.size) x to y else y to x
    return long.subList(0, short.size) == short
}

// ─── 9. Refund linking ──────────────────────────────────────────────────────

/**
 * Pairs each refund (a credit in the Refund category) with the purchase it most likely
 * reverses: same merchant, paid before the refund (up to 90 days), amount at least the
 * refund. Several partial refunds can link to one purchase until it is fully refunded.
 */
object RefundLinker {
    fun link(txns: List<Transaction>): Map<Long, Long> {
        val refunds = txns.filter { it.type == TransactionType.CREDIT && it.category == Category.REFUND && !it.isTransfer && merchantRoot(it.merchant) != null }
            .sortedBy { it.occurredAt }
        if (refunds.isEmpty()) return emptyMap()
        val purchasesByFirst = txns.filter { it.isSpend }.groupBy { merchantWords(it.merchant).firstOrNull() }
        val refunded = HashMap<Long, Long>()
        val out = HashMap<Long, Long>()
        for (r in refunds) {
            val candidates = purchasesByFirst[merchantWords(r.merchant).firstOrNull()].orEmpty().filter { p ->
                sameMerchant(p.merchant, r.merchant) && p.occurredAt <= r.occurredAt && r.occurredAt - p.occurredAt <= 90 * DAY &&
                    p.amountPaise - (refunded[p.id] ?: 0L) >= r.amountPaise
            }
            // Prefer an exact amount match, then the most recent purchase
            val best = candidates.minWithOrNull(compareBy<Transaction>({ if (it.amountPaise == r.amountPaise) 0 else 1 }, { r.occurredAt - it.occurredAt })) ?: continue
            out[r.id] = best.id
            refunded[best.id] = (refunded[best.id] ?: 0L) + r.amountPaise
        }
        return out
    }

    /** purchase id → total refunded so far. */
    fun refundedByPurchase(txns: List<Transaction>, links: Map<Long, Long> = link(txns)): Map<Long, Long> {
        val byId = txns.associateBy { it.id }
        return links.entries.groupBy({ it.value }, { byId[it.key]?.amountPaise ?: 0L }).mapValues { it.value.sum() }
    }
}

// ─── 8. Tax helper (Indian income tax, old regime deductions) ───────────────

enum class TaxSection(val code: String, val title: String, val limitPaise: Long?) {
    S80C("80C", "Life insurance, ELSS, PPF, tuition fees", 1_50_000_00L),
    S80CCD("80CCD(1B)", "NPS (extra)", 50_000_00L),
    S80D("80D", "Health insurance", 25_000_00L),
    S80G("80G", "Donations", null),
}

data class TaxItem(val transaction: Transaction, val section: TaxSection)
data class TaxSummary(val fyStart: LocalDate, val items: List<TaxItem>) {
    fun total(s: TaxSection) = items.filter { it.section == s }.sumOf { it.transaction.amountPaise }
    val label: String get() = "FY ${fyStart.year}-${(fyStart.year + 1) % 100}"
}

object TaxHelper {
    private val healthWords = listOf("health insurance", "mediclaim", "star health", "niva bupa", "care health", "hdfc ergo", "aditya birla health", "manipal cigna", "health premium")
    private val lifeWords = listOf("lic", "life insurance", "hdfc life", "icici pru", "sbi life", "max life", "tata aia", "kotak life", "bajaj allianz life", "term plan", "term insurance")
    private val c80Words = listOf("elss", "tax saver", "taxsaver", "ppf", "public provident", "sukanya", "ssy", "nsc", "national savings", "tuition", "school fee", "school fees", "college fee", "tax saving fd")
    private val npsWords = listOf("nps", "national pension", "pran")
    private val donationWords = listOf("donation", "charity", "pm cares", "ngo", "giveindia", "give india", "ketto", "milaap", "akshaya patra", "cry")

    fun fyStart(today: LocalDate): LocalDate = LocalDate.of(if (today.monthValue >= 4) today.year else today.year - 1, 4, 1)

    fun sectionOf(t: Transaction): TaxSection? {
        if (!t.isSpend) return null
        val tags = t.tags.orEmpty().lowercase().split(Regex("[,\\s]+")).toSet()
        TaxSection.entries.firstOrNull { s -> s.code.lowercase() in tags || s.code.lowercase().substringBefore("(") in tags }?.let { return it }
        val text = " " + "${t.merchant.orEmpty()} ${t.notes.orEmpty()} ${t.rawBody.orEmpty()}".lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " "
        fun has(ws: List<String>) = ws.any { text.contains(" $it ") }
        return when {
            has(healthWords) -> TaxSection.S80D
            has(npsWords) -> TaxSection.S80CCD
            has(lifeWords) || has(c80Words) -> TaxSection.S80C
            t.category == Category.INSURANCE -> TaxSection.S80C
            has(donationWords) -> TaxSection.S80G
            else -> null
        }
    }

    fun summarize(txns: List<Transaction>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): TaxSummary {
        val start = fyStart(today)
        val end = start.plusYears(1).minusDays(1)
        val items = txns.mapNotNull { t ->
            val d = t.date(zone)
            if (d.isBefore(start) || d.isAfter(end)) null else sectionOf(t)?.let { TaxItem(t, it) }
        }.sortedByDescending { it.transaction.occurredAt }
        return TaxSummary(start, items)
    }
}

// ─── 11. Safe to spend today ────────────────────────────────────────────────

enum class SafeBasis { BUDGET, INCOME }
data class SafeToSpend(
    val basis: SafeBasis,
    val dailyPaise: Long,        // what each remaining day can take
    val leftTodayPaise: Long,    // dailyPaise minus what was already spent today (can be < 0)
    val spentTodayPaise: Long,
    val remainingPaise: Long,    // left for the rest of the cycle after upcoming repeating payments
    val upcomingPaise: Long,     // repeating payments still expected this cycle
    val daysLeft: Int,
)

object SafeToSpendCalc {
    fun compute(
        txns: List<Transaction>, overallBudgetPaise: Long?, today: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis(),
    ): SafeToSpend? {
        val cycle = BillingCycle.cycleOf(today)
        val start = BillingCycle.startDate(cycle)
        val end = BillingCycle.endDate(cycle)
        val inCycle = txns.filter { val d = it.date(zone); !d.isBefore(start) && !d.isAfter(end) }
        val spentBeforeToday = inCycle.filter { it.isSpend && it.date(zone).isBefore(today) }.sumOf { it.ownSharePaise() }
        val spentToday = inCycle.filter { it.isSpend && it.date(zone) == today }.sumOf { it.ownSharePaise() }
        val links = RefundLinker.link(txns)
        val refundsBack = inCycle.filter { it.id in links }.sumOf { it.amountPaise }

        val (basis, pot) = when {
            overallBudgetPaise != null && overallBudgetPaise > 0 -> SafeBasis.BUDGET to overallBudgetPaise
            else -> {
                val income = inCycle.filter { it.isIncome && !it.isCreditCard && it.id !in links }.sumOf { it.amountPaise }
                    .takeIf { it > 0 } ?: averageIncome(txns, cycle, zone)
                if (income <= 0) return null
                // Keep 20% aside as savings when there is no budget
                SafeBasis.INCOME to income * 80 / 100
            }
        }
        val endMillis = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        // Monthly-or-longer repeating payments (rent, EMIs, subscriptions) still due before the cycle ends
        val upcoming = RecurringDetector.detect(txns, now)
            .filter { it.nextExpectedAt in now..endMillis && it.intervalDays >= 25 }
            .sumOf { it.typicalAmountPaise }
        val daysLeft = (end.toEpochDay() - today.toEpochDay() + 1).toInt().coerceAtLeast(1)
        val remainingIncludingToday = pot - spentBeforeToday + refundsBack - upcoming
        val daily = (remainingIncludingToday / daysLeft).coerceAtLeast(0)
        return SafeToSpend(basis, daily, daily - spentToday, spentToday, remainingIncludingToday - spentToday, upcoming, daysLeft)
    }

    private fun averageIncome(txns: List<Transaction>, cycle: YearMonth, zone: ZoneId): Long {
        val prev = (1..3).map { cycle.minusMonths(it.toLong()) }
        val totals = prev.map { c -> txns.filter { it.isIncome && !it.isCreditCard && BillingCycle.cycleOf(it.date(zone)) == c }.sumOf { it.amountPaise } }.filter { it > 0 }
        return if (totals.isEmpty()) 0 else totals.sum() / totals.size
    }
}

// ─── 7. Year in review ──────────────────────────────────────────────────────

data class YearReview(
    val year: Int,
    val spentPaise: Long,
    val earnedPaise: Long,
    val transactionCount: Int,
    val byMonth: List<Pair<YearMonth, Long>>,
    val topCategories: List<Pair<Category, Long>>,
    val topMerchants: List<Triple<String, Long, Int>>,   // name, total, visits
    val biggest: Transaction?,
    val busiestWeekday: DayOfWeek?,
    val noSpendDays: Int,
    val daysCounted: Int,
) {
    val savedPaise: Long get() = earnedPaise - spentPaise
    val biggestMonth: Pair<YearMonth, Long>? get() = byMonth.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    val quietestMonth: Pair<YearMonth, Long>? get() = byMonth.filter { it.second > 0 }.minByOrNull { it.second }
}

object YearReviewBuilder {
    fun years(txns: List<Transaction>, zone: ZoneId = ZoneId.systemDefault()): List<Int> =
        txns.map { it.date(zone).year }.distinct().sortedDescending()

    fun build(txns: List<Transaction>, year: Int, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): YearReview {
        val inYear = txns.filter { it.date(zone).year == year }
        val spends = inYear.filter { it.isSpend }
        val links = RefundLinker.link(txns)
        val refunded = RefundLinker.refundedByPurchase(txns, links)
        fun net(t: Transaction) = (t.ownSharePaise() - (refunded[t.id] ?: 0L)).coerceAtLeast(0)
        val byMonth = (1..12).map { m -> YearMonth.of(year, m) }.map { ym -> ym to spends.filter { YearMonth.from(it.date(zone)) == ym }.sumOf(::net) }
        val topCats = spends.groupBy { it.category }.mapValues { e -> e.value.sumOf(::net) }.toList().sortedByDescending { it.second }.take(5)
        val topMerchants = spends.filter { !it.merchant.isNullOrBlank() }.groupBy { merchantRoot(it.merchant) ?: it.merchant!!.lowercase() }
            .map { (_, g) -> Triple(g.groupingBy { it.merchant!!.trim() }.eachCount().maxBy { it.value }.key, g.sumOf(::net), g.size) }
            .sortedByDescending { it.second }.take(5)
        val weekday = spends.groupBy { it.date(zone).dayOfWeek }.maxByOrNull { e -> e.value.sumOf(::net) }?.key
        val first = LocalDate.of(year, 1, 1)
        val last = minOf(LocalDate.of(year, 12, 31), today)
        val startCount = maxOf(first, txns.minOfOrNull { it.date(zone) } ?: first)
        val days = if (last.isBefore(startCount)) 0 else (last.toEpochDay() - startCount.toEpochDay() + 1).toInt()
        val spendDays = spends.map { it.date(zone) }.toSet()
        val noSpend = (0 until days).count { startCount.plusDays(it.toLong()) !in spendDays }
        return YearReview(
            year = year,
            spentPaise = spends.sumOf(::net),
            earnedPaise = inYear.filter { it.isIncome && !it.isCreditCard && it.id !in links }.sumOf { it.amountPaise },
            transactionCount = inYear.size,
            byMonth = byMonth,
            topCategories = topCats,
            topMerchants = topMerchants,
            biggest = spends.maxByOrNull { it.ownSharePaise() },
            busiestWeekday = weekday,
            noSpendDays = noSpend,
            daysCounted = days,
        )
    }
}

// ─── 12. Streaks and challenges ─────────────────────────────────────────────

enum class ChallengeType(val english: String, val emoji: String) {
    NO_DELIVERY("No food delivery", "🥡"),
    NO_SHOPPING("No online shopping", "🛍️"),
    NO_CABS("No cabs", "🚕"),
    DAILY_LIMIT("Stay under a daily limit", "🎯"),
    NO_SPEND_WEEKEND("No-spend weekend", "🏡"),
}

data class Challenge(val type: ChallengeType, val start: LocalDate, val days: Int, val limitPaise: Long? = null) {
    val end: LocalDate get() = start.plusDays(days - 1L)
}

enum class ChallengeState { ACTIVE, WON, LOST }
data class ChallengeProgress(val challenge: Challenge, val state: ChallengeState, val daysDone: Int, val brokenOn: LocalDate?, val brokenBy: Transaction?)

object Challenges {
    private val deliveryApps = listOf("swiggy", "zomato", "eatsure", "eatclub", "magicpin", "box8", "faasos", "behrouz", "dominos", "domino")
    private val shoppingApps = listOf("amazon", "amzn", "flipkart", "myntra", "meesho", "ajio", "nykaa", "tata cliq", "snapdeal", "shopsy")
    private val cabApps = listOf("uber", "ola", "rapido", "blusmart", "namma yatri")

    private fun mentions(t: Transaction, words: List<String>): Boolean {
        val text = " " + t.merchant.orEmpty().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ") + " "
        return words.any { text.contains(" $it ") }
    }

    /** Whether [t] breaks a challenge of [type] (for DAILY_LIMIT it's checked per day instead). */
    fun breaks(type: ChallengeType, t: Transaction): Boolean = t.isSpend && when (type) {
        ChallengeType.NO_DELIVERY -> mentions(t, deliveryApps) && t.category != Category.GROCERIES
        ChallengeType.NO_SHOPPING -> mentions(t, shoppingApps) || t.category == Category.SHOPPING
        ChallengeType.NO_CABS -> mentions(t, cabApps)
        ChallengeType.NO_SPEND_WEEKEND -> true
        ChallengeType.DAILY_LIMIT -> false
    }

    fun progress(c: Challenge, txns: List<Transaction>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): ChallengeProgress {
        val inRange = txns.filter { val d = it.date(zone); !d.isBefore(c.start) && !d.isAfter(minOf(c.end, today)) }.sortedBy { it.occurredAt }
        var broken: Pair<LocalDate, Transaction?>? = null
        if (c.type == ChallengeType.DAILY_LIMIT) {
            val limit = c.limitPaise ?: 0
            inRange.filter { it.isSpend }.groupBy { it.date(zone) }.toSortedMap().entries.firstOrNull { e -> e.value.sumOf { it.ownSharePaise() } > limit }
                ?.let { broken = it.key to it.value.maxBy { t -> t.ownSharePaise() } }
        } else {
            inRange.firstOrNull { breaks(c.type, it) }?.let { broken = it.date(zone) to it }
        }
        val daysDone = (minOf(today, c.end).toEpochDay() - c.start.toEpochDay() + 1).toInt().coerceIn(0, c.days)
        val state = when {
            broken != null -> ChallengeState.LOST
            today.isAfter(c.end) -> ChallengeState.WON
            else -> ChallengeState.ACTIVE
        }
        return ChallengeProgress(c, state, daysDone, broken?.first, broken?.second)
    }

    /** Next Saturday–Sunday (or this one, if today is a weekend day). */
    fun weekendStart(today: LocalDate): LocalDate = when (today.dayOfWeek) {
        DayOfWeek.SATURDAY -> today
        DayOfWeek.SUNDAY -> today
        else -> today.plusDays((DayOfWeek.SATURDAY.value - today.dayOfWeek.value).toLong())
    }
}

data class Streak(val current: Int, val best: Int)

object Streaks {
    /** Days in a row (ending today, or yesterday if today is still under way) spent at or under [dailyLimitPaise]. */
    fun underLimit(txns: List<Transaction>, dailyLimitPaise: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Streak {
        val first = txns.minOfOrNull { it.date(zone) } ?: return Streak(0, 0)
        val perDay = txns.filter { it.isSpend }.groupBy { it.date(zone) }.mapValues { e -> e.value.sumOf { it.ownSharePaise() } }
        var best = 0; var run = 0
        var d = first
        while (!d.isAfter(today)) {
            if ((perDay[d] ?: 0L) <= dailyLimitPaise) { run++; best = maxOf(best, run) } else if (d != today) run = 0
            d = d.plusDays(1)
        }
        // A busy today doesn't end the streak until the day is over
        return Streak(run, best)
    }

    fun noSpendDaysThisCycle(txns: List<Transaction>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Int {
        val start = BillingCycle.startDate(BillingCycle.cycleOf(today))
        val spendDays = txns.filter { it.isSpend }.map { it.date(zone) }.toSet()
        return (0 until (today.toEpochDay() - start.toEpochDay()).toInt()).count { start.plusDays(it.toLong()) !in spendDays }
    }
}

// ─── 10. Subscription manager ───────────────────────────────────────────────

data class SubscriptionInfo(
    val payment: RecurringPayment,
    val monthlyPaise: Long,
    val yearlyPaise: Long,
    val lastAmountPaise: Long,
    val previousAmountPaise: Long?,
) {
    /** Last charge is more than 3% above the one before. */
    val priceRise: Boolean get() = previousAmountPaise != null && lastAmountPaise > previousAmountPaise * 103 / 100
}

object Subscriptions {
    fun list(txns: List<Transaction>, now: Long = System.currentTimeMillis()): List<SubscriptionInfo> {
        val byMerchant = txns.filter { it.isSpend && !it.merchant.isNullOrBlank() }.groupBy { it.merchant!!.trim().lowercase() }
        return RecurringDetector.detect(txns, now).filter { it.intervalDays >= 6 }.map { r ->
            val items = byMerchant[r.merchant.lowercase()].orEmpty().sortedBy { it.occurredAt }.distinctBy { it.occurredAt / DAY }
            val interval = r.intervalDays.coerceAtLeast(1)
            SubscriptionInfo(
                payment = r,
                monthlyPaise = (r.typicalAmountPaise * 30.4 / interval).roundToLong(),
                yearlyPaise = (r.typicalAmountPaise * 365.0 / interval).roundToLong(),
                lastAmountPaise = items.lastOrNull()?.amountPaise ?: r.typicalAmountPaise,
                previousAmountPaise = items.dropLast(1).lastOrNull()?.amountPaise,
            )
        }.sortedByDescending { it.yearlyPaise }
    }
}

// ─── 13. Merchant page ──────────────────────────────────────────────────────

data class MerchantStats(
    val name: String,
    val transactions: List<Transaction>,
    val totalPaise: Long,
    val visits: Int,
    val averagePaise: Long,
    val firstAt: Long?,
    val lastAt: Long?,
    val averageGapDays: Int?,
    val byMonth: List<Pair<YearMonth, Long>>,   // last 12 cycles, oldest first
    val mainCategory: Category?,
    val shareOfSpendPercent: Int,
)

object MerchantAnalyzer {
    fun of(name: String, txns: List<Transaction>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): MerchantStats {
        val mine = txns.filter { it.merchant != null && (sameMerchant(it.merchant, name) || it.merchant.equals(name, ignoreCase = true)) }
            .sortedByDescending { it.occurredAt }
        val spends = mine.filter { it.isSpend }
        val total = spends.sumOf { it.ownSharePaise() }
        val days = spends.map { it.occurredAt / DAY }.distinct().sorted()
        val gap = if (days.size >= 2) ((days.last() - days.first()) / (days.size - 1)).toInt() else null
        val cur = BillingCycle.cycleOf(today)
        val months = (11 downTo 0).map { cur.minusMonths(it.toLong()) }
        val byMonth = months.map { m -> m to spends.filter { BillingCycle.cycleOf(it.date(zone)) == m }.sumOf { it.ownSharePaise() } }
        val allSpend = txns.filter { it.isSpend }.sumOf { it.ownSharePaise() }.coerceAtLeast(1)
        return MerchantStats(
            name = mine.groupingBy { it.merchant!!.trim() }.eachCount().maxByOrNull { it.value }?.key ?: name,
            transactions = mine,
            totalPaise = total,
            visits = spends.size,
            averagePaise = if (spends.isEmpty()) 0 else total / spends.size,
            firstAt = mine.minOfOrNull { it.occurredAt },
            lastAt = mine.maxOfOrNull { it.occurredAt },
            averageGapDays = gap,
            byMonth = byMonth,
            mainCategory = spends.groupingBy { it.category }.eachCount().maxByOrNull { it.value }?.key,
            shareOfSpendPercent = (total * 100 / allSpend).toInt(),
        )
    }
}

// ─── 14. Plain-words search ─────────────────────────────────────────────────

data class SmartFilter(
    val category: Category? = null,
    val merchant: String? = null,
    val from: LocalDate? = null,
    val to: LocalDate? = null,
    val periodLabel: String? = null,
    val minPaise: Long? = null,
    val maxPaise: Long? = null,
    val type: TransactionType? = null,
    val leftoverText: String = "",
) {
    val isStructured: Boolean get() = category != null || merchant != null || from != null || minPaise != null || maxPaise != null || type != null
    fun matches(t: Transaction, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val d = t.date(zone)
        if (from != null && d.isBefore(from)) return false
        if (to != null && d.isAfter(to)) return false
        if (category != null && t.category != category) return false
        if (merchant != null && t.merchant?.lowercase()?.contains(merchant) != true) return false
        if (minPaise != null && t.amountPaise < minPaise) return false
        if (maxPaise != null && t.amountPaise > maxPaise) return false
        if (type != null && t.type != type) return false
        return true
    }
}

object SmartSearch {
    private val over = Regex("(?:over|above|more than|greater than|at least|min(?:imum)?|>=?|से ज़्यादा|से अधिक)\\s*(?:₹|rs\\.?|inr)?\\s*(\\d[\\d,]*(?:\\.\\d+)?)(?:\\s*(k|lakh|l)(?![\\p{L}]))?", RegexOption.IGNORE_CASE)
    private val under = Regex("(?:under|below|less than|at most|max(?:imum)?|<=?|से कम)\\s*(?:₹|rs\\.?|inr)?\\s*(\\d[\\d,]*(?:\\.\\d+)?)(?:\\s*(k|lakh|l)(?![\\p{L}]))?", RegexOption.IGNORE_CASE)
    private val between = Regex("between\\s*(?:₹|rs\\.?)?\\s*(\\d[\\d,]*)\\s*(k(?![\\p{L}]))?\\s*(?:and|-|to)\\s*(?:₹|rs\\.?)?\\s*(\\d[\\d,]*)\\s*(k(?![\\p{L}]))?", RegexOption.IGNORE_CASE)

    private fun paise(num: String, suffix: String?): Long? {
        val v = num.replace(",", "").toDoubleOrNull() ?: return null
        val mult = when (suffix?.lowercase()) { "k" -> 1_000.0; "l", "lakh" -> 1_00_000.0; else -> 1.0 }
        return Math.round(v * mult * 100)
    }

    /**
     * Reads things like "food over 500 last month", "swiggy this week", "income in march",
     * "between 1k and 5k". Words it can't place are kept for plain text search.
     */
    fun parse(query: String, txns: List<Transaction>, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): SmartFilter {
        val text = query.trim().lowercase()
        if (text.length < 3) return SmartFilter(leftoverText = query.trim())
        val d = com.smartspend.ai.ai.AdvisorData(transactions = txns, zone = zone, now = now)
        var rest = text
        var min: Long? = null; var max: Long? = null
        between.find(rest)?.let { m -> min = paise(m.groupValues[1], m.groupValues[2]); max = paise(m.groupValues[3], m.groupValues[4]); rest = rest.replace(m.value, " ") }
        over.find(rest)?.let { m -> min = paise(m.groupValues[1], m.groupValues[2]); rest = rest.replace(m.value, " ") }
        under.find(rest)?.let { m -> max = paise(m.groupValues[1], m.groupValues[2]); rest = rest.replace(m.value, " ") }

        val period = com.smartspend.ai.ai.QueryParser.parsePeriod(rest, d)
        val subject = com.smartspend.ai.ai.QueryParser.parseSubject(rest, d)
        val type = when {
            Regex("\\b(income|salary|received|credits?|credited)\\b").containsMatchIn(rest) -> TransactionType.CREDIT
            Regex("\\b(spent|spends?|spending|expenses?|debits?|debited|paid)\\b").containsMatchIn(rest) -> TransactionType.DEBIT
            else -> null
        }
        val category = subject.category?.takeIf { type != TransactionType.CREDIT }
        val merchant = subject.merchantToken
        // What's left once recognised words are taken out goes to normal text search
        val known = Regex("\\b(last|this|past|previous|next|in|on|at|for|of|the|from|to|and|week|weeks|month|months|year|years|days?|today|yesterday|all|time|spent|spend|spends|spending|expenses?|income|salary|received|paid|credits?|debits?|credited|debited|show|me|my|transactions?)\\b")
        val structured = period != null || category != null || merchant != null || min != null || max != null || type != null
        var leftover = if (structured) rest.replace(known, " ") else text
        category?.let { c -> com.smartspend.ai.ai.QueryParser.categoryWords.firstOrNull { it.first == c }?.second?.forEach { w -> leftover = leftover.replace(Regex("\\b" + Regex.escape(w.removeSuffix("*")) + "\\w*"), " ") } }
        merchant?.let { leftover = leftover.replace(Regex("\\b" + Regex.escape(it) + "\\w*"), " ") }
        leftover = leftover.replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\b(month|months|week|weeks|days?)\\b"), " ").replace(Regex("\\s+"), " ").trim()
        // Drop leftover words that are month names, numbers, or very short
        leftover = leftover.split(" ").filter { w -> w.length >= 3 && w.none(Char::isDigit) && java.time.Month.entries.none { m -> m.name.lowercase().startsWith(w) } }.joinToString(" ")
        return SmartFilter(
            category = category, merchant = merchant, from = period?.from, to = period?.to, periodLabel = period?.label,
            minPaise = min, maxPaise = max, type = type, leftoverText = leftover,
        )
    }
}
