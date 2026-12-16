package com.smartspend.ai.domain

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.extractVpaHandle
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.data.ruleKeyFor
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.sms.Categorizer
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

data class CategorySuggestion(
    val category: Category,
    val customCategory: String? = null,
    val type: TransactionType,
    val reason: String
)

/**
 * Axio-style smart categorization helper: combines history/VPA matching, keyword scores,
 * custom category names, and Indian spend context (credit card, micro-UPI, time-of-day,
 * recurring intervals) to surface ranked 1-tap suggestions.
 */
object SmartCategorizer {

    private val fillerTokens = setOf(
        "the", "and", "for", "from", "with", "pvt", "ltd", "limited", "private", "india",
        "services", "service", "solutions", "store", "stores", "shop", "enterprises",
        "traders", "payment", "payments", "pay", "online", "pos", "upi", "qr"
    )

    fun uncategorizedSpends(txns: List<Transaction>): List<Transaction> =
        txns.filter {
            it.type == TransactionType.DEBIT && !it.isTransfer &&
                it.category == Category.OTHER && it.customCategory.isNullOrBlank()
        }.sortedByDescending { it.occurredAt }

    fun displayTarget(t: Transaction): String {
        val m = t.merchant?.trim()
        if (!m.isNullOrBlank() && !m.equals(Categorizer.QR_MERCHANT, ignoreCase = true)) return m
        extractVpaHandle(t.rawBody)?.let { return it }
        return t.sender?.takeIf { it.isNotBlank() } ?: tr("Unknown")
    }

    fun countSimilarOtherTransactions(target: Transaction, all: List<Transaction>): Int {
        val key = ruleKeyFor(target.merchant, target.rawBody) ?: return 0
        return all.count {
            it.id != target.id &&
                it.type == target.type &&
                ruleKeyFor(it.merchant, it.rawBody) == key
        }
    }

    fun parseCustomCategoryNames(raw: String?): List<String> =
        raw.orEmpty()
            .split(",")
            .mapNotNull { it.substringBefore("|").trim().takeIf { s -> s.isNotEmpty() } }
            .distinct()

    fun suggest(
        target: Transaction,
        history: List<Transaction>,
        customSpendNames: List<String> = emptyList(),
        customCreditNames: List<String> = emptyList(),
        zone: ZoneId = ZoneId.systemDefault(),
        limit: Int = 4
    ): List<CategorySuggestion> {
        if (target.type == TransactionType.CREDIT) {
            return suggestCredit(target, history, customCreditNames, limit)
        }
        return suggestDebit(target, history, customSpendNames, zone, limit)
    }

    private fun suggestCredit(
        target: Transaction,
        history: List<Transaction>,
        customCreditNames: List<String>,
        limit: Int
    ): List<CategorySuggestion> {
        val scores = linkedMapOf<Pair<Category, String?>, Pair<Double, String>>()
        fun addScore(cat: Category, custom: String?, pts: Double, reason: String) {
            val k = cat to custom
            val prev = scores[k]
            if (prev == null) scores[k] = pts to reason
            else scores[k] = (prev.first + pts) to (if (pts > prev.first) reason else prev.second)
        }

        val targetKey = ruleKeyFor(target.merchant, target.rawBody)
        if (targetKey != null) {
            history.filter {
                it.id != target.id && it.type == TransactionType.CREDIT &&
                    ruleKeyFor(it.merchant, it.rawBody) == targetKey
            }.forEach { past ->
                addScore(past.category, past.customCategory, 8.0, tr("Used previously"))
            }
        }

        val classified = Categorizer.classify(target.merchant, target.rawBody.orEmpty(), TransactionType.CREDIT)
        if (classified == Category.REFUND) {
            addScore(Category.REFUND, null, 6.0, tr("Matched refund keywords"))
            addScore(Category.INCOME, null, 2.0, tr("Credit transaction"))
        } else {
            addScore(Category.INCOME, null, 6.0, tr("Credit transaction"))
            addScore(Category.REFUND, null, 2.5, tr("Money returned"))
        }

        val haystack = "${target.merchant.orEmpty()} ${target.rawBody.orEmpty()}".lowercase()
        customCreditNames.forEach { cname ->
            val words = cname.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
            val hit = words.any { w -> Regex("\\b" + Regex.escape(w) + "\\b").containsMatchIn(haystack) }
            addScore(Category.INCOME, cname, if (hit) 7.0 else 1.5, if (hit) tr("Matches custom category") else tr("Custom credit category"))
        }

        return scores.entries
            .sortedByDescending { it.value.first }
            .take(limit)
            .map { (k, v) -> CategorySuggestion(k.first, k.second, TransactionType.CREDIT, v.second) }
    }

    private fun suggestDebit(
        target: Transaction,
        history: List<Transaction>,
        customSpendNames: List<String>,
        zone: ZoneId,
        limit: Int
    ): List<CategorySuggestion> {
        val scores = linkedMapOf<Pair<Category, String?>, Pair<Double, String>>()
        fun addScore(cat: Category, custom: String?, pts: Double, reason: String) {
            if (cat == Category.OTHER && custom.isNullOrBlank()) return
            if (cat == Category.INCOME || cat == Category.REFUND) return
            val k = cat to custom
            val prev = scores[k]
            if (prev == null) scores[k] = pts to reason
            else scores[k] = (prev.first + pts) to (if (pts >= prev.first) reason else prev.second)
        }

        // 1. User's past exact merchant or QR VPA history
        val targetKey = ruleKeyFor(target.merchant, target.rawBody)
        if (targetKey != null) {
            history.filter {
                it.id != target.id && it.type == TransactionType.DEBIT && !it.isTransfer &&
                    (it.category != Category.OTHER || !it.customCategory.isNullOrBlank()) &&
                    ruleKeyFor(it.merchant, it.rawBody) == targetKey
            }.forEach { past ->
                addScore(past.category, past.customCategory, 10.0, tr("Past choice for this merchant"))
            }
        }

        // 2. Custom spend categories matching merchant/SMS keywords or past history
        val haystack = "${target.merchant.orEmpty()} ${extractVpaHandle(target.rawBody).orEmpty()} ${target.rawBody.orEmpty()}".lowercase()
        customSpendNames.forEach { cname ->
            val words = cname.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 3 }
            if (words.any { w -> Regex("\\b" + Regex.escape(w) + "\\b").containsMatchIn(haystack) }) {
                addScore(Category.OTHER, cname, 6.5, tr("Matches custom category"))
            }
        }

        // 3. Token overlap with previously categorized merchants in history
        val targetTokens = meaningfulTokens(target.merchant)
        if (targetTokens.isNotEmpty()) {
            history.filter {
                it.id != target.id && it.type == TransactionType.DEBIT && !it.isTransfer &&
                    (it.category != Category.OTHER || !it.customCategory.isNullOrBlank()) &&
                    !it.merchant.isNullOrBlank()
            }.forEach { past ->
                val pastTokens = meaningfulTokens(past.merchant)
                if (targetTokens.any { it in pastTokens }) {
                    addScore(past.category, past.customCategory, 4.5, tr("Similar merchant in history"))
                }
            }
        }

        // 4. Built-in Categorizer rule scores
        Categorizer.scoreCategories(target.merchant, target.rawBody.orEmpty(), target.type)
            .take(3)
            .forEach { (cat, rawScore) ->
                addScore(cat, null, (rawScore * 1.4).coerceAtLeast(3.0), tr("Matched keywords"))
            }

        // 5. Behavioral & Indian spend heuristics (Axio-style context signals)
        if (target.paymentMode == PaymentMode.ATM) {
            addScore(Category.CASH, null, 8.0, tr("ATM cash withdrawal"))
        }

        val amountRs = target.ownSharePaise() / 100.0
        val zdt = Instant.ofEpochMilli(target.occurredAt).atZone(zone)
        val hour = zdt.hour

        // Check monthly repeating interval in history (±15% amount, 24..37 days apart)
        val repeatsMonthly = target.ownSharePaise() >= 15_000L && history.any { other ->
            other.id != target.id && other.type == TransactionType.DEBIT &&
                abs(other.occurredAt - target.occurredAt) in (24L * 86_400_000L)..(37L * 86_400_000L) &&
                abs(other.ownSharePaise() - target.ownSharePaise()) <= (target.ownSharePaise() * 15L) / 100L
        }
        if (repeatsMonthly) {
            addScore(Category.SUBSCRIPTIONS, null, 2.4, tr("Repeats monthly"))
            addScore(Category.BILLS, null, 2.2, tr("Repeats monthly"))
            addScore(Category.RENT, null, 1.8, tr("Repeats monthly"))
        }

        if (target.isCreditCard || target.paymentMode == PaymentMode.CARD) {
            when {
                amountRs >= 1500 -> {
                    addScore(Category.SHOPPING, null, 2.2, tr("Card purchase pattern"))
                    addScore(Category.TRAVEL, null, 1.4, tr("Card purchase pattern"))
                }
                amountRs in 400.0..3000.0 && (target.ownSharePaise() % 100_00L == 0L) -> {
                    addScore(Category.FUEL, null, 1.7, tr("Round card amount"))
                    addScore(Category.SHOPPING, null, 1.5, tr("Card purchase"))
                }
            }
            if (hour in 12..15 || hour in 19..23) {
                addScore(Category.FOOD, null, 1.8, tr("Dining hours"))
                addScore(Category.ENTERTAINMENT, null, 1.2, tr("Evening card spend"))
            } else {
                addScore(Category.FOOD, null, 1.4, tr("Common card spend"))
                addScore(Category.SUBSCRIPTIONS, null, 1.1, tr("Card charge"))
            }
        } else {
            when {
                amountRs <= 150 -> {
                    addScore(Category.FOOD, null, 2.2, tr("Small daily UPI/QR spend"))
                    addScore(Category.TRAVEL, null, 1.6, tr("Short ride or commute"))
                    addScore(Category.GROCERIES, null, 1.5, tr("Daily essentials"))
                }
                amountRs <= 1200 -> {
                    addScore(Category.GROCERIES, null, 1.9, tr("Typical kirana/grocery amount"))
                    addScore(Category.FOOD, null, 1.8, tr("Typical meal/order amount"))
                    addScore(Category.HEALTH, null, 1.1, tr("Pharmacy/store range"))
                }
                amountRs >= 4000 && target.ownSharePaise() % 500_00L == 0L -> {
                    addScore(Category.RENT, null, 1.8, tr("Large round transfer"))
                    addScore(Category.SHOPPING, null, 1.4, tr("High-value purchase"))
                    addScore(Category.BILLS, null, 1.2, tr("Monthly bill range"))
                }
                else -> {
                    addScore(Category.SHOPPING, null, 1.6, tr("Retail spend range"))
                    addScore(Category.FOOD, null, 1.3, tr("Dining range"))
                    addScore(Category.GROCERIES, null, 1.2, tr("Household spend"))
                }
            }
        }

        // Fill fallback diversity if < limit
        val defaults = listOf(Category.FOOD, Category.GROCERIES, Category.SHOPPING, Category.BILLS, Category.TRAVEL)
        defaults.forEach { d -> addScore(d, null, 0.2, tr("Common category")) }

        return scores.entries
            .sortedByDescending { it.value.first }
            .take(limit)
            .map { (k, v) -> CategorySuggestion(k.first, k.second, TransactionType.DEBIT, v.second) }
    }

    private fun meaningfulTokens(merchant: String?): Set<String> {
        if (merchant.isNullOrBlank() || merchant.equals(Categorizer.QR_MERCHANT, ignoreCase = true)) return emptySet()
        return merchant.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 && it !in fillerTokens }
            .toSet()
    }
}
