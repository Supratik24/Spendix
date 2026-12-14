package com.smartspend.ai.ai

import com.smartspend.ai.data.Budget
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Goal
import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.domain.BudgetMath
import com.smartspend.ai.domain.GoalMath
import com.smartspend.ai.domain.RecurringDetector
import com.smartspend.ai.domain.RecurringPayment
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.label
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

/**
 * The on-device money assistant: no API key, no network, nothing leaves the phone.
 *
 * It reads a question ("how much on Swiggy last month?", "can I afford 20k?", "anything unusual?"),
 * works out what is being asked (intent), for which period, and about what (category, merchant
 * or payment mode), then answers from the user's own transactions with real numbers.
 * Short follow-ups ("and last month?", "what about Uber?") reuse the previous question.
 */

data class AdvisorData(
    val transactions: List<Transaction>,
    val budgets: List<Budget> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val overallBudgetPaise: Long? = null,
    val userName: String? = null,
    /** The month the user is looking at in the app; null = all time. */
    val focusCycle: YearMonth? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
    val now: Long = System.currentTimeMillis(),
) {
    val today: LocalDate = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    internal val currentCycle: YearMonth = BillingCycle.cycleOf(today)
    internal fun dateOf(t: Transaction): LocalDate = Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate()
    internal val recurring: List<RecurringPayment> by lazy { RecurringDetector.detect(transactions, now) }
    internal val firstDate: LocalDate? by lazy { transactions.minOfOrNull { it.occurredAt }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } }
}

data class Period(val from: LocalDate, val to: LocalDate, val label: String, val cycle: YearMonth? = null) {
    operator fun contains(d: LocalDate) = !d.isBefore(from) && !d.isAfter(to)
    fun elapsedDays(today: LocalDate): Int = (minOf(to, today).toEpochDay() - from.toEpochDay() + 1).toInt().coerceAtLeast(1)
}

data class Subject(
    val category: Category? = null,
    val merchantToken: String? = null,
    val merchantLabel: String? = null,
    val mode: PaymentMode? = null,
) {
    val isEmpty: Boolean get() = category == null && merchantToken == null && mode == null

    fun matches(t: Transaction): Boolean =
        (category == null || t.category == category) &&
            (merchantToken == null || Words.tokens(t.merchant.orEmpty().lowercase()).contains(merchantToken)) &&
            (mode == null || t.paymentMode == mode)

    fun matches(r: RecurringPayment): Boolean =
        (category == null || r.category == category) &&
            (merchantToken == null || Words.tokens(r.merchant.lowercase()).contains(merchantToken))

    /** " on Food", " at Swiggy", " by UPI" (leading space) or "" for everything. */
    val phrase: String get() {
        val what = when {
            merchantLabel != null -> tr("at %1\$s", merchantLabel)
            category != null -> tr("on %1\$s", category.label())
            else -> null
        }
        val how = mode?.let { tr("by %1\$s", it.label) }
        return listOfNotNull(what, how).joinToString(" ").let { if (it.isEmpty()) "" else " $it" }
    }

    val name: String? get() = merchantLabel ?: category?.label() ?: mode?.label
}

enum class Intent {
    GREETING, THANKS, HELP, JOKE, TAX, AFFORD, FORECAST, SUBSCRIPTIONS, UNUSUAL, SAVE_TIPS, GOALS,
    BUDGET_PLAN, COMPARE, WEEKDAY, LARGEST, TOP_CATEGORIES, TOP_MERCHANTS, COUNT, AVERAGE, INCOME,
    LIST, SAVINGS, SUMMARY, SPEND, UNKNOWN
}

data class Query(
    val intent: Intent,
    val period: Period? = null,
    val months: List<YearMonth> = emptyList(),
    val subject: Subject = Subject(),
    val amountPaise: Long? = null,
)

/** A tappable follow-up. [query] is answered directly, so the chip never gets misread. */
data class Suggestion(val text: String, val query: Query)

data class Answer(val text: String, val suggestions: List<Suggestion>, val query: Query)

enum class Tone { ALERT, WARN, INFO, GOOD }

data class SmartInsight(val emoji: String, val title: String, val body: String, val tone: Tone, val ask: Suggestion? = null)

// ─── Words & parsing ────────────────────────────────────────────────────────

internal object Words {
    private val cache = HashMap<String, Regex>()
    private const val L = "\\p{L}\\p{M}\\p{N}"

    fun tokens(s: String): List<String> = s.split(Regex("[^$L]+")).filter { it.isNotBlank() }

    /** Whole-word match; a trailing '*' matches any ending ("subscri*"). Spaces match any whitespace. */
    fun has(text: String, vararg words: String): Boolean = words.any { w ->
        val r = synchronized(cache) {
            cache.getOrPut(w) {
                val prefix = w.endsWith("*")
                val core = w.removeSuffix("*").split(" ").joinToString("\\s+") { Regex.escape(it) }
                Regex("(?<![$L])$core" + if (prefix) "" else "(?![$L])")
            }
        }
        r.containsMatchIn(text)
    }

    fun levenshtein(a: String, b: String): Int {
        if (abs(a.length - b.length) > 1) return 2
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
}

internal object QueryParser {
    val categoryWords: List<Pair<Category, List<String>>> = listOf(
        Category.GROCERIES to listOf("grocer*", "kirana", "sabzi", "vegetable*", "fruit*", "milk", "doodh", "supermarket", "किराना", "राशन", "सब्ज़ी", "सब्जी"),
        Category.FOOD to listOf("food", "eat*", "dining", "dine", "restaurant*", "cafe*", "coffee", "lunch", "dinner", "breakfast", "snack*", "khana", "khaana", "khane", "खाना", "खाने"),
        Category.FUEL to listOf("fuel", "petrol", "diesel", "cng", "पेट्रोल", "डीज़ल"),
        Category.TRAVEL to listOf("travel*", "trip", "trips", "cab", "cabs", "taxi", "auto", "metro", "bus", "train", "trains", "flight*", "hotel*", "commut*", "transport*", "यात्रा", "सफ़र"),
        Category.SHOPPING to listOf("shopping", "clothes", "clothing", "shoes", "fashion", "electronics", "gadget*", "खरीदारी", "ख़रीदारी", "शॉपिंग"),
        Category.RENT to listOf("rent", "rents", "landlord", "किराया"),
        Category.SUBSCRIPTIONS to listOf("subscription*", "ott", "netflix", "spotify", "membership*", "सब्सक्रिप्शन"),
        Category.BILLS to listOf("bill", "bills", "electricity", "utilit*", "gas", "wifi", "internet", "broadband", "recharge*", "बिल", "बिजली"),
        Category.PERSONAL_CARE to listOf("salon", "haircut", "parlour", "parlor", "spa", "grooming", "cosmetic*", "सैलून"),
        Category.EDUCATION to listOf("education", "school", "college", "tuition", "course*", "school fee*", "college fee*", "coaching", "books", "पढ़ाई", "शिक्षा", "स्कूल"),
        Category.HOUSEHOLD to listOf("household", "furniture", "repair*", "maid", "laundry", "घर"),
        Category.INSURANCE to listOf("insurance", "premium", "policy", "बीमा"),
        Category.LOAN_EMI to listOf("emi", "emis", "loan", "loans", "लोन", "ईएमआई"),
        Category.FEES to listOf("charges", "penalty", "bank fee*", "late fee*", "शुल्क"),
        Category.TAXES to listOf("tax", "taxes", "gst", "tds", "टैक्स"),
        Category.GIFTS to listOf("gift*", "donation*", "charity", "दान", "तोहफ़ा", "तोहफा"),
        Category.HEALTH to listOf("health", "medical", "medicine*", "doctor*", "hospital*", "pharmacy", "chemist", "dawai", "दवा", "दवाई", "स्वास्थ्य"),
        Category.ENTERTAINMENT to listOf("entertainment", "movie*", "film*", "party", "parties", "concert*", "gaming", "मनोरंजन", "फ़िल्म", "फिल्म"),
        Category.INVESTMENT to listOf("investment*", "investing", "sip", "sips", "mutual fund*", "stock*", "shares", "निवेश"),
    )

    val modeWords: List<Pair<PaymentMode, List<String>>> = listOf(
        PaymentMode.UPI to listOf("upi", "gpay", "google pay", "phonepe", "bhim"),
        PaymentMode.CASH to listOf("cash", "nakad", "नकद", "कैश"),
        PaymentMode.CARD to listOf("card", "cards", "credit card", "debit card", "कार्ड"),
        PaymentMode.NETBANKING to listOf("net banking", "netbanking", "neft", "imps"),
        PaymentMode.ATM to listOf("atm"),
    )

    /** First match wins, so the order matters. */
    val intentWords: List<Pair<Intent, List<String>>> = listOf(
        Intent.HELP to listOf("help", "what can you do", "what can you", "what can i ask", "options", "commands", "मदद"),
        Intent.JOKE to listOf("joke", "funny", "मज़ाक", "चुटकुला"),
        Intent.TAX to listOf("tax", "taxes", "80c", "80d", "itr", "टैक्स"),
        Intent.AFFORD to listOf("afford*", "can i buy", "should i buy", "can i spend", "can i get", "le sakta", "le sakti", "kharid*", "खरीद*", "ख़रीद*"),
        Intent.FORECAST to listOf("forecast*", "predict*", "projection", "projected", "end of the month", "end of month", "month end", "on track", "will i", "stay within", "within budget", "within my budget", "how much more can i", "left to spend", "safe to spend", "can i still spend"),
        Intent.SUBSCRIPTIONS to listOf("subscription*", "recurring", "repeating", "emi", "emis", "bills due", "upcoming", "renew*", "auto debit", "autopay", "सब्सक्रिप्शन"),
        Intent.UNUSUAL to listOf("unusual", "strange", "weird", "anomal*", "spike*", "suspicious", "duplicate*", "double charge*", "charged twice", "fraud*", "careful", "warning*", "alert*", "worr*", "risk*", "wrong", "odd", "stand out", "stands out"),
        Intent.SAVINGS to listOf("how much did i save", "how much have i saved", "how much i saved", "my savings", "savings rate", "kitna bacha*", "कितना बचा*"),
        Intent.SAVE_TIPS to listOf("save", "saving", "cut", "cut down", "reduce", "spend less", "tips", "tip", "where can i", "bachat", "bachau*", "बचत", "बचाऊ*", "बचाएँ"),
        Intent.GOALS to listOf("goal", "goals", "लक्ष्य"),
        Intent.BUDGET_PLAN to listOf("budget*", "plan", "allocate", "allocation", "how much should i spend", "बजट"),
        Intent.COMPARE to listOf("compare*", "comparison", "vs", "versus", "more than", "less than", "than last", "increase*", "decrease*", "went up", "went down", "trend*", "difference", "तुलना"),
        Intent.WEEKDAY to listOf("which day", "weekday*", "weekend*", "day of the week", "days of the week"),
        Intent.LARGEST to listOf("largest", "biggest transaction*", "biggest purchase*", "biggest payment*", "biggest spend*", "most expensive", "highest transaction*", "big purchase*", "big payments", "costliest", "सबसे बड़ी", "सबसे बड़े"),
        Intent.TOP_CATEGORIES to listOf("biggest expense*", "top categor*", "categor*", "breakdown", "money go*", "highest expense*", "most on", "spend most on"),
        Intent.TOP_MERCHANTS to listOf("where", "which shop*", "which store*", "which app*", "merchant*", "top shops", "top stores", "most at", "कहाँ", "कहां"),
        Intent.COUNT to listOf("how many", "how often", "times", "kitni baar", "kitne baar", "कितनी बार"),
        Intent.AVERAGE to listOf("average", "avg", "per day", "a day", "daily", "per order", "per week", "per month", "typical*", "औसत"),
        Intent.INCOME to listOf("earn*", "income", "salary", "received", "credited", "got paid", "kamai", "kamaya", "कमाई", "आय", "सैलरी"),
        Intent.LIST to listOf("show", "list", "recent", "latest", "last few", "dikhao", "दिखाओ", "दिखाएँ"),
        Intent.SUMMARY to listOf("summary", "summar*", "overview", "how am i doing", "how are my", "how is my", "habit*", "pattern*", "health", "report", "review", "analy*", "सारांश", "आदत*"),
        Intent.SPEND to listOf("how much", "spent", "spend", "spending", "spends", "kitna", "kitne", "kharch*", "total", "cost*", "paid", "खर्च*", "कितना", "कितने"),
    )

    private val greetingWords = setOf("hi", "hello", "hey", "hii", "hiii", "helo", "namaste", "namaskar", "hola", "yo", "sup", "good", "morning", "evening", "afternoon", "there", "spendix", "नमस्ते", "नमस्कार")
    private val thanksWords = listOf("thanks", "thank you", "thx", "ty", "shukriya", "dhanyavad", "धन्यवाद", "शुक्रिया", "great", "awesome", "nice", "cool", "ok", "okay")
    private val followUpStarts = listOf("and", "what about", "how about", "aur", "or", "then", "same for", "और", "क्या")
    private val conversational = setOf(Intent.GREETING, Intent.THANKS, Intent.HELP, Intent.JOKE, Intent.UNKNOWN, Intent.TAX)
    private val subjectless = setOf(Intent.TOP_CATEGORIES, Intent.SUMMARY, Intent.BUDGET_PLAN, Intent.SUBSCRIPTIONS, Intent.GOALS, Intent.UNUSUAL, Intent.SAVE_TIPS, Intent.SAVINGS, Intent.INCOME, Intent.AFFORD)

    private val manualStop = setOf(
        "how", "much", "many", "did", "does", "do", "was", "were", "is", "are", "am", "the", "my", "me", "mine", "what", "which", "who", "for", "this",
        "that", "last", "month", "months", "week", "weeks", "year", "years", "day", "days", "money", "and", "about", "all", "can", "will", "with",
        "from", "than", "more", "less", "order", "orders", "ordered", "pay", "payment", "payments", "transaction", "transactions", "give", "tell",
        "please", "you", "your", "have", "has", "had", "been", "into", "out", "get", "got", "buy", "bought", "make", "made", "much", "spent",
        "spend", "spending", "since", "till", "until", "upto", "past", "previous", "current", "next", "so", "far", "far", "there", "any", "some",
        "kitna", "kitne", "kitni", "kiya", "kiye", "hai", "hain", "tha", "thi", "mera", "meri", "mere", "maine", "par", "pe", "aur", "se", "ko",
        "hua", "hue", "mahine", "mahina", "hafte", "saal", "din", "baar", "ab", "tak", "rupees", "rupee", "inr", "lakh", "thousand", "hazar",
        "january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december",
        "jan", "feb", "mar", "apr", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec", "today", "yesterday", "ever", "overall",
    )
    private val keywordList: List<String> by lazy {
        (categoryWords.flatMap { it.second } + modeWords.flatMap { it.second } + intentWords.flatMap { it.second } + thanksWords)
            .filter { !it.contains(' ') }
    }

    private fun isKeyword(token: String): Boolean = token in manualStop || keywordList.any { kw ->
        if (kw.endsWith("*")) token.startsWith(kw.dropLast(1)) else token == kw
    }

    private val merchantNoise = setOf("upi", "pvt", "ltd", "limited", "india", "private", "payment", "payments", "pay", "the", "and", "store",
        "services", "service", "technologies", "tech", "retail", "online", "com", "www", "bank", "transfer", "from", "via", "ref", "mr", "mrs", "ms")

    fun parse(question: String, d: AdvisorData, previous: Query?): Query {
        val text = question.lowercase(Locale.ROOT).trim()
        val tokens = Words.tokens(text)
        val period = parsePeriod(text, d)
        val months = monthMentions(text, d.today)
        val subject = parseSubject(text, d)
        val amount = parseAmount(text)

        var intent: Intent? = when {
            tokens.isNotEmpty() && tokens.size <= 5 && tokens.all { it in greetingWords } -> Intent.GREETING
            tokens.size <= 4 && thanksWords.any { Words.has(text, it) } && intentWords.none { (_, w) -> Words.has(text, *w.toTypedArray()) } -> Intent.THANKS
            else -> intentWords.firstOrNull { (_, w) -> Words.has(text, *w.toTypedArray()) }?.first
        }
        // "can I afford" with no amount = how much is safe to spend
        if (intent == Intent.AFFORD && amount == null) intent = Intent.FORECAST
        // A number with "buy" or "spend" in it reads as an affordability question
        if (amount != null && intent in setOf(null, Intent.SPEND) && Words.has(text, "buy", "spend", "purchase")) intent = Intent.AFFORD

        val prev = previous?.takeIf { it.intent !in conversational }
        val followUp = prev != null && (followUpStarts.any { text.startsWith("$it ") } || tokens.size <= 4)
        if (intent == null) intent = when {
            followUp -> prev!!.intent
            !subject.isEmpty || period != null || months.isNotEmpty() -> Intent.SPEND
            else -> Intent.UNKNOWN
        }
        val finalSubject = if (subject.isEmpty && followUp && intent !in subjectless) prev!!.subject else subject
        val finalPeriod = period ?: if (followUp) prev!!.period else null
        return Query(intent, finalPeriod, months, finalSubject, amount)
    }

    fun parsePeriod(text: String, d: AdvisorData): Period? {
        val today = d.today
        val cur = d.currentCycle
        Regex("(?:last|past|previous|pichle|pichhle|पिछले)\\s+(\\d{1,4})\\s+(days?|din|दिन|weeks?|hafte|हफ़्ते|हफ्ते|months?|mahine|महीने)").find(text)?.let { m ->
            val n = m.groupValues[1].toLong().coerceIn(1, 3650)
            val unit = m.groupValues[2]
            return when {
                unit.startsWith("day") || unit == "din" || unit == "दिन" ->
                    if (n == 1L) Period(today, today, tr("today")) else Period(today.minusDays(n - 1), today, tr("in the last %1\$s days", n))
                unit.startsWith("week") || unit == "hafte" || unit.startsWith("हफ") ->
                    Period(today.minusDays(n * 7 - 1), today, tr("in the last %1\$s weeks", n))
                else -> if (n == 1L) Periods.ofCycle(cur.minusMonths(1), today)
                else Period(today.minusMonths(n).plusDays(1), today, tr("in the last %1\$s months", n))
            }
        }
        return when {
            Words.has(text, "today", "aaj", "आज") -> Period(today, today, tr("today"))
            Words.has(text, "yesterday", "kal", "कल") -> today.minusDays(1).let { Period(it, it, tr("yesterday")) }
            Words.has(text, "this week", "is hafte", "इस हफ़्ते", "इस हफ्ते") ->
                Period(today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), today, tr("this week"))
            Words.has(text, "last week", "previous week", "pichle hafte", "पिछले हफ़्ते", "पिछले हफ्ते") -> {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1)
                Period(monday, monday.plusDays(6), tr("last week"))
            }
            Words.has(text, "this month", "is mahine", "current month", "month so far", "इस महीने", "यह महीना") -> Periods.ofCycle(cur, today)
            Words.has(text, "last month", "previous month", "pichle mahine", "pichhle mahine", "पिछले महीने", "पिछला महीना") -> Periods.ofCycle(cur.minusMonths(1), today)
            Words.has(text, "this year", "is saal", "इस साल") -> Period(today.withDayOfYear(1), today, tr("this year"))
            Words.has(text, "last year", "pichle saal", "पिछले साल") ->
                today.minusYears(1).let { Period(it.withDayOfYear(1), it.withDayOfYear(it.lengthOfYear()), tr("last year")) }
            Words.has(text, "all time", "ever", "overall", "lifetime", "since i started", "since the start", "in total", "अब तक") -> Periods.allTime(d)
            else -> monthMentions(text, today).firstOrNull()?.let { Periods.ofCycle(it, today) }
        }
    }

    private val monthNumbers = mapOf(
        "january" to 1, "jan" to 1, "february" to 2, "feb" to 2, "march" to 3, "mar" to 3, "april" to 4, "apr" to 4, "may" to 5,
        "june" to 6, "jun" to 6, "july" to 7, "jul" to 7, "august" to 8, "aug" to 8, "september" to 9, "sept" to 9, "sep" to 9,
        "october" to 10, "oct" to 10, "november" to 11, "nov" to 11, "december" to 12, "dec" to 12,
    )
    private val monthRegex = Regex("(?<![\\p{L}])(" + monthNumbers.keys.sortedByDescending { it.length }.joinToString("|") + ")(?![\\p{L}])(?:\\s+(\\d{4}))?")

    fun monthMentions(text: String, today: LocalDate): List<YearMonth> = monthRegex.findAll(text).mapNotNull { m ->
        val name = m.groupValues[1]
        // "may" is usually the verb; only take it as a month when it clearly is one
        if (name == "may" && m.groupValues[2].isEmpty() &&
            !Regex("(?:in|of|for|during|since|from|and|vs|versus|till|until)\\s+may$").containsMatchIn(text.substring(0, m.range.last + 1))
        ) return@mapNotNull null
        val month = monthNumbers.getValue(name)
        val year = m.groupValues[2].toIntOrNull() ?: if (month > today.monthValue) today.year - 1 else today.year
        YearMonth.of(year, month)
    }.distinct().toList()

    fun parseSubject(text: String, d: AdvisorData): Subject {
        val mode = modeWords.firstOrNull { (_, w) -> Words.has(text, *w.toTypedArray()) }?.first
        val merchant = findMerchant(text, d)
        val category = if (merchant == null) categoryWords.firstOrNull { (_, w) -> Words.has(text, *w.toTypedArray()) }?.first else null
        return Subject(category, merchant?.first, merchant?.second, mode)
    }

    /** Finds a merchant from the user's own data named in the question, allowing one typo. */
    fun findMerchant(text: String, d: AdvisorData): Pair<String, String>? {
        val qTokens = Words.tokens(text).filter { it.length >= 3 && it.none(Char::isDigit) && !isKeyword(it) }
        if (qTokens.isEmpty()) return null
        val byToken = HashMap<String, MutableList<String>>()
        d.transactions.forEach { t ->
            val m = t.merchant?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            Words.tokens(m.lowercase()).filter { it.length >= 3 && it !in merchantNoise }.distinct()
                .forEach { byToken.getOrPut(it) { mutableListOf() }.add(m) }
        }
        var best: Triple<String, List<String>, Int>? = null
        for (q in qTokens) for ((tok, names) in byToken) {
            val exact = tok == q
            val ok = exact || (q.length >= 4 && tok.startsWith(q)) || (q.length >= 5 && tok.length >= 5 && Words.levenshtein(q, tok) <= 1)
            if (!ok) continue
            val score = names.size + if (exact) 1_000_000 else 0
            if (best == null || score > best.third) best = Triple(tok, names, score)
        }
        val b = best ?: return null
        val distinct = b.second.map { it.lowercase() }.distinct()
        val label = if (distinct.size == 1) b.second.groupingBy { it }.eachCount().maxBy { it.value }.key
        else b.first.replaceFirstChar { it.titlecase(Locale.ROOT) }
        return b.first to label
    }

    private val amountRegex = Regex("(₹|rs\\.?|inr)?\\s*(\\d+(?:,\\d+)*(?:\\.\\d+)?)\\s*(k|thousand|lakhs?|lacs?|l|hazaa?r|हज़ार|हजार|लाख)?(?![\\p{L}\\p{N}])")

    fun parseAmount(text: String): Long? = amountRegex.findAll(text).mapNotNull { m ->
        val num = m.groupValues[2].replace(",", "").toDoubleOrNull() ?: return@mapNotNull null
        val suffix = m.groupValues[3]
        val mult = when {
            suffix.isEmpty() -> 1.0
            suffix == "k" || suffix == "thousand" || suffix.startsWith("haza") || suffix == "हज़ार" || suffix == "हजार" -> 1_000.0
            else -> 1_00_000.0
        }
        val marked = m.groupValues[1].isNotEmpty() || suffix.isNotEmpty()
        val v = num * mult
        val looksLikeYear = !marked && v in 1990.0..2100.0 && num % 1.0 == 0.0
        if ((!marked && v < 100) || looksLikeYear) null else Math.round(v * 100)
    }.maxOrNull()
}

internal object Periods {
    fun ofCycle(ym: YearMonth, today: LocalDate): Period {
        val cur = BillingCycle.cycleOf(today)
        val label = when (ym) {
            cur -> tr("this month")
            cur.minusMonths(1) -> tr("last month")
            else -> tr("in %1\$s", BillingCycle.label(ym, "MMMM yyyy"))
        }
        return Period(BillingCycle.startDate(ym), BillingCycle.endDate(ym), label, ym)
    }

    fun allTime(d: AdvisorData): Period = Period(d.firstDate ?: d.today, d.today, tr("since you started"))

    /** The period to compare against: the one before, cut to the same length when [p] is still running. */
    fun comparable(p: Period, d: AdvisorData): Period {
        if (p.cycle != null) {
            val prev = ofCycle(p.cycle.minusMonths(1), d.today)
            return if (d.today in p) prev.copy(to = minOf(prev.to, prev.from.plusDays(p.elapsedDays(d.today) - 1L)), label = tr("at this point last month"))
            else prev
        }
        val len = p.to.toEpochDay() - p.from.toEpochDay() + 1
        return Period(p.from.minusDays(len), p.from.minusDays(1), tr("in the %1\$s days before", len))
    }
}

// ─── The advisor ────────────────────────────────────────────────────────────

object LocalAdvisor {
    private const val DAY = 86_400_000L
    private val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale("en", "IN"))
    private val deliveryWords = listOf("swiggy", "zomato", "eatsure", "domino*", "pizza*", "mcdonald*", "kfc", "faasos", "behrouz", "box8", "eat club")
    private val insuranceWords = listOf("insurance", "star health", "ergo", "niva", "bupa", "care health", "icici lombard", "lic", "policybazaar", "acko", "digit")

    fun answer(question: String, d: AdvisorData, previous: Query? = null): Answer =
        answerQuery(QueryParser.parse(question, d, previous), d)

    fun answerQuery(q: Query, d: AdvisorData): Answer {
        val p = q.period ?: defaultPeriod(d)
        val (text, suggestions) = when (q.intent) {
            Intent.GREETING -> greeting(d)
            Intent.THANKS -> tr("Happy to help! Ask me anything else about your money.") to starterSuggestions(d)
            Intent.HELP -> help() to starterSuggestions(d)
            Intent.JOKE -> tr("Why did the banker break up with his girlfriend? He lost interest! 😂 But seriously, let's look at your budget...") to listOf(sForecast(d))
            Intent.TAX -> tax(d)
            Intent.AFFORD -> afford(d, q.amountPaise ?: 0L)
            Intent.FORECAST -> forecastAnswer(d, q.subject)
            Intent.SUBSCRIPTIONS -> subscriptions(d, q.subject)
            Intent.UNUSUAL -> unusual(d, q.period ?: Periods.ofCycle(d.focusCycle ?: d.currentCycle, d.today))
            Intent.SAVE_TIPS -> saveTips(d)
            Intent.GOALS -> goals(d)
            Intent.BUDGET_PLAN -> budgetPlan(d)
            Intent.COMPARE -> compare(d, q, p)
            Intent.WEEKDAY -> weekday(d, q.period, q.subject)
            Intent.LARGEST -> largest(d, p, q.subject)
            Intent.TOP_CATEGORIES -> topCategories(d, p)
            Intent.TOP_MERCHANTS -> topMerchants(d, p, q.subject)
            Intent.COUNT -> count(d, p, q.subject)
            Intent.AVERAGE -> average(d, p, q.subject)
            Intent.INCOME -> income(d, p)
            Intent.LIST -> list(d, p, q.subject)
            Intent.SAVINGS -> savings(d, p)
            Intent.SUMMARY -> summary(d, p)
            Intent.SPEND -> spend(d, p, q.subject)
            Intent.UNKNOWN -> unknown(d, p)
        }
        return Answer(text, suggestions.distinctBy { it.text }.take(3), q.copy(period = q.period ?: p))
    }

    fun starterSuggestions(d: AdvisorData): List<Suggestion> = listOf(
        Suggestion(tr("How am I doing this month?"), Query(Intent.SUMMARY, Periods.ofCycle(d.currentCycle, d.today))),
        sForecast(d),
        Suggestion(tr("Anything unusual?"), Query(Intent.UNUSUAL)),
        Suggestion(tr("Where can I save?"), Query(Intent.SAVE_TIPS)),
        Suggestion(tr("Show my subscriptions"), Query(Intent.SUBSCRIPTIONS)),
    )

    private fun sForecast(d: AdvisorData) = Suggestion(tr("Will I stay within budget?"), Query(Intent.FORECAST))
    private fun sCompare(p: Period, s: Subject) = Suggestion(tr("Compare with before"), Query(Intent.COMPARE, p, subject = s))
    private fun sTopMerchants(p: Period, s: Subject) = Suggestion(tr("Where did it go?"), Query(Intent.TOP_MERCHANTS, p, subject = s))
    private fun sLargest(p: Period, s: Subject) = Suggestion(tr("Biggest payments"), Query(Intent.LARGEST, p, subject = s))
    private fun sTips() = Suggestion(tr("Where can I save?"), Query(Intent.SAVE_TIPS))
    private fun sUnusual() = Suggestion(tr("Anything unusual?"), Query(Intent.UNUSUAL))
    private fun sCategories(p: Period) = Suggestion(tr("Top categories"), Query(Intent.TOP_CATEGORIES, p))

    private fun defaultPeriod(d: AdvisorData): Period = d.focusCycle?.let { Periods.ofCycle(it, d.today) } ?: Periods.allTime(d)

    // ── Data helpers ──

    internal fun rupees(p: Long): String = "₹" + formatMoney(Math.round(p / 100.0) * 100)
    private fun pct(part: Long, whole: Long): Int = if (whole <= 0) 0 else Math.round(part * 100.0 / whole).toInt()
    private fun change(now: Long, before: Long): Int? = if (before <= 0) null else Math.round((now - before) * 100.0 / before).toInt()
    private fun date(t: Transaction, d: AdvisorData) = d.dateOf(t).format(dayFmt)
    private fun countText(n: Int) = if (n == 1) tr("1 payment") else tr("%1\$s payments", n)
    private fun joinAnd(items: List<String>): String = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " " + tr("and") + " " + items.last()
    }

    private fun spends(d: AdvisorData, p: Period, s: Subject = Subject()) =
        d.transactions.filter { it.isSpend && d.dateOf(it) in p && s.matches(it) }

    private fun incomes(d: AdvisorData, p: Period) =
        d.transactions.filter { it.isIncome && !it.isCreditCard && d.dateOf(it) in p }

    private fun List<Transaction>.total() = sumOf { it.ownSharePaise() }

    private fun merchantName(t: Transaction): String = t.merchant?.trim()?.takeIf { it.isNotEmpty() } ?: t.category.label()

    private fun byMerchant(list: List<Transaction>): List<Triple<String, Long, Int>> =
        list.groupBy { merchantName(it).lowercase() }
            .map { (_, g) -> Triple(g.groupingBy { merchantName(it) }.eachCount().maxBy { it.value }.key, g.total(), g.size) }
            .sortedByDescending { it.second }

    private fun median(values: List<Long>): Long = if (values.isEmpty()) 0 else values.sorted()[values.size / 2]

    /** Complete months before the current one that have any data, newest first (max 3). */
    private fun historyCycles(d: AdvisorData, max: Int = 3): List<YearMonth> {
        val first = d.firstDate ?: return emptyList()
        return (1..12).map { d.currentCycle.minusMonths(it.toLong()) }
            .filter { !BillingCycle.endDate(it).isBefore(first) }
            .take(max)
    }

    private fun cycleSpend(d: AdvisorData, ym: YearMonth, s: Subject = Subject(), upToDay: Int? = null): Long {
        val p = Periods.ofCycle(ym, d.today)
        val to = if (upToDay != null) minOf(p.to, p.from.plusDays(upToDay - 1L)) else p.to
        return spends(d, p.copy(to = to), s).total()
    }

    private fun avgMonthlyIncome(d: AdvisorData): Long {
        val cycles = historyCycles(d)
        if (cycles.isEmpty()) return 0
        return cycles.sumOf { incomes(d, Periods.ofCycle(it, d.today)).sumOf { t -> t.amountPaise } } / cycles.size
    }

    private fun avgMonthlySavings(d: AdvisorData): Long? {
        val cycles = historyCycles(d)
        if (cycles.isEmpty()) return null
        return cycles.sumOf { ym ->
            val p = Periods.ofCycle(ym, d.today)
            incomes(d, p).sumOf { it.amountPaise } - spends(d, p).total()
        } / cycles.size
    }

    // ── Forecast ──

    data class Forecast(val spentSoFar: Long, val projected: Long, val dailyRate: Long, val upcoming: Long, val daysLeft: Int, val enoughData: Boolean)

    fun forecast(d: AdvisorData, s: Subject = Subject()): Forecast {
        val cycle = Periods.ofCycle(d.currentCycle, d.today)
        val spent = spends(d, cycle, s).total()
        val daysLeft = (cycle.to.toEpochDay() - d.today.toEpochDay()).toInt().coerceAtLeast(0)
        val recurringNames = d.recurring.map { it.merchant.lowercase() }.toSet()
        // Day-to-day pace from the last 4 weeks, leaving out repeating bills and one-off big payments
        val windowStart = d.today.minusDays(27)
        val dataDays = (d.today.toEpochDay() - maxOf(windowStart, d.firstDate ?: d.today).toEpochDay() + 1).toInt().coerceIn(1, 28)
        val amounts = d.transactions.filter {
            it.isSpend && s.matches(it) && d.dateOf(it).let { dt -> !dt.isBefore(windowStart) && !dt.isAfter(d.today) } &&
                it.merchant?.trim()?.lowercase() !in recurringNames
        }.map { it.ownSharePaise() }
        val med = median(amounts)
        val trimmed = if (amounts.size >= 8) amounts.filter { it <= med * 8 } else amounts
        val daily = trimmed.sum() / dataDays
        val endMillis = cycle.to.plusDays(1).atStartOfDay(d.zone).toInstant().toEpochMilli()
        val upcoming = d.recurring.filter { s.matches(it) && it.nextExpectedAt > d.now && it.nextExpectedAt < endMillis }.sumOf { it.typicalAmountPaise }
        return Forecast(spent, spent + daily * daysLeft + upcoming, daily, upcoming, daysLeft, dataDays >= 5 || amounts.size >= 5)
    }

    private fun budgetFor(d: AdvisorData, s: Subject): Long? = when {
        s.isEmpty -> d.overallBudgetPaise
        s.category != null && s.merchantToken == null && s.mode == null -> d.budgets.firstOrNull { it.category == s.category }?.limitPaise
        else -> null
    }

    private fun forecastAnswer(d: AdvisorData, s: Subject): Pair<String, List<Suggestion>> {
        val f = forecast(d, s)
        if (!f.enoughData) return tr("I need a few more days of spending before I can forecast this month. Check back soon!") to listOf(sTips())
        val lines = mutableListOf<String>()
        lines += if (f.daysLeft == 0) tr("Today is the last day of this month. You've spent %1\$s%2\$s so far.", rupees(f.spentSoFar), s.phrase)
        else tr("You've spent %1\$s%2\$s so far this month, with %3\$s days to go.", rupees(f.spentSoFar), s.phrase, f.daysLeft)
        if (f.daysLeft > 0) lines += if (f.upcoming > 0)
            tr("At your usual pace (about %1\$s a day) plus %2\$s of expected repeating payments, you'll end the month around %3\$s.", rupees(f.dailyRate), rupees(f.upcoming), rupees(f.projected))
        else tr("At your usual pace (about %1\$s a day), you'll end the month around %2\$s.", rupees(f.dailyRate), rupees(f.projected))

        val budget = budgetFor(d, s)
        val income = incomes(d, Periods.ofCycle(d.currentCycle, d.today)).sumOf { it.amountPaise }.takeIf { it > 0 } ?: avgMonthlyIncome(d)
        when {
            budget != null && f.spentSoFar > budget ->
                lines += tr("⚠️ You're already %1\$s over your %2\$s budget.", rupees(f.spentSoFar - budget), rupees(budget))
            budget != null && f.projected <= budget ->
                lines += tr("✅ That's within your %1\$s budget, with about %2\$s to spare. You can spend up to %3\$s a day and stay on track.",
                    rupees(budget), rupees(budget - f.projected), rupees((budget - f.spentSoFar - f.upcoming).coerceAtLeast(0) / f.daysLeft.coerceAtLeast(1)))
            budget != null -> {
                val safe = (budget - f.spentSoFar - f.upcoming).coerceAtLeast(0) / f.daysLeft.coerceAtLeast(1)
                lines += tr("⚠️ That's about %1\$s over your %2\$s budget. To stay within it, keep to %3\$s a day from now.", rupees(f.projected - budget), rupees(budget), rupees(safe))
            }
            s.isEmpty && income > 0 && f.projected > income ->
                lines += tr("⚠️ That's %1\$s more than your income of about %2\$s.", rupees(f.projected - income), rupees(income))
            s.isEmpty && income > 0 ->
                lines += tr("That would leave about %1\$s of your %2\$s income (%3\$s%% saved).", rupees(income - f.projected), rupees(income), pct(income - f.projected, income))
            s.isEmpty -> lines += tr("Tip: set a monthly budget in Plan and I'll tell you how much is safe to spend each day.")
        }
        return lines.joinToString("\n") to listOf(sTips(), sUnusual(), Suggestion(tr("Show my subscriptions"), Query(Intent.SUBSCRIPTIONS)))
    }

    // ── Afford ──

    private fun afford(d: AdvisorData, amount: Long): Pair<String, List<Suggestion>> {
        val f = forecast(d)
        val cycleIncome = incomes(d, Periods.ofCycle(d.currentCycle, d.today)).sumOf { it.amountPaise }
        val income = cycleIncome.takeIf { it > 0 } ?: avgMonthlyIncome(d)
        val budget = d.overallBudgetPaise
        val avgSave = avgMonthlySavings(d) ?: 0L
        val follow = listOf(sTips(), sForecast(d))
        if (income <= 0 && budget == null) {
            return tr("I can't see any income yet, so I can't judge this one. Once your salary SMS comes in (or you add your income), ask me again.") to follow
        }
        val leftover = if (budget != null) budget - f.projected else income - f.projected
        val text = when {
            leftover >= amount * 5 / 4 -> tr("Yes, comfortably. You're on course to have about %1\$s left this month, so %2\$s would still leave %3\$s.", rupees(leftover), rupees(amount), rupees(leftover - amount))
            leftover >= amount -> tr("Yes, but only just. You're on course to have about %1\$s left this month, and %2\$s would use almost all of it.", rupees(leftover), rupees(amount))
            avgSave > 0 -> {
                val short = amount - leftover.coerceAtLeast(0)
                val months = ceil(short.toDouble() / avgSave).toInt().coerceAtLeast(1)
                val start = if (leftover <= 0) tr("Not this month: you're on course to have nothing left over.")
                else tr("Not comfortably this month: you'll have about %1\$s left, which is %2\$s short.", rupees(leftover), rupees(short))
                start + " " + if (months == 1) tr("You usually save about %1\$s a month, so you could set it aside by next month.", rupees(avgSave))
                else tr("You usually save about %1\$s a month, so you could set it aside in about %2\$s months.", rupees(avgSave), months)
            }
            else -> {
                val top = topCategory(d)
                tr("Not right now: you're on course to have little or nothing left this month, and you haven't been saving in recent months.") +
                    (top?.let { " " + tr("Trimming %1\$s would be the place to start.", it.label()) } ?: "")
            }
        }
        val extra = if (income > 0 && amount > income) "\n" + tr("It's more than a month's income, so consider saving up for it as a goal instead of paying from this month's money.") else ""
        return text + extra to follow
    }

    private fun topCategory(d: AdvisorData): Category? =
        spends(d, Periods.ofCycle(d.currentCycle, d.today)).groupBy { it.category }.maxByOrNull { it.value.total() }?.key

    // ── Spending questions ──

    private fun spend(d: AdvisorData, p: Period, s: Subject): Pair<String, List<Suggestion>> {
        val list = spends(d, p, s)
        val total = list.total()
        val follow = listOf(sCompare(p, s), if (s.merchantToken == null) sTopMerchants(p, s) else sLargest(p, s), sTips())
        if (list.isEmpty()) return tr("You didn't spend anything%1\$s %2\$s.", s.phrase, p.label) to listOf(sCategories(p), sTips())
        val lines = mutableListOf(tr("You spent %1\$s%2\$s %3\$s across %4\$s.", rupees(total), s.phrase, p.label, countText(list.size)))
        val cmp = Periods.comparable(p, d)
        if (d.firstDate != null && !cmp.to.isBefore(d.firstDate)) {
            val before = spends(d, cmp, s).total()
            change(total, before)?.let { c ->
                lines += when {
                    abs(c) < 5 -> tr("About the same as %1\$s (%2\$s).", cmp.label, rupees(before))
                    c > 0 -> tr("That's %1\$s%% more than %2\$s (%3\$s).", c, cmp.label, rupees(before))
                    else -> tr("That's %1\$s%% less than %2\$s (%3\$s).", -c, cmp.label, rupees(before))
                }
            }
        }
        if (s.merchantToken == null) {
            val top = byMerchant(list).take(2).filter { it.second > 0 }
            if (top.isNotEmpty()) lines += tr("Most of it went to %1\$s.", joinAnd(top.map { "${it.first} (${rupees(it.second)})" }))
        }
        if (!s.isEmpty) {
            val all = spends(d, p).total()
            if (all > 0) lines += tr("That's %1\$s%% of everything you spent %2\$s.", pct(total, all), p.label)
        }
        return lines.joinToString(" ") to follow
    }

    private fun income(d: AdvisorData, p: Period): Pair<String, List<Suggestion>> {
        val list = incomes(d, p)
        val follow = listOf(Suggestion(tr("How much did I save?"), Query(Intent.SAVINGS, p)), sCategories(p))
        if (list.isEmpty()) return tr("I don't see any income %1\$s.", p.label) to follow
        val total = list.sumOf { it.amountPaise }
        val lines = mutableListOf(tr("You received %1\$s %2\$s in %3\$s.", rupees(total), p.label, countText(list.size)))
        val sources = list.groupBy { merchantName(it).lowercase() }.map { (_, g) -> merchantName(g.first()) to g.sumOf { it.amountPaise } }
            .sortedByDescending { it.second }.take(3)
        if (sources.isNotEmpty()) lines += tr("Biggest sources: %1\$s.", joinAnd(sources.map { "${it.first} (${rupees(it.second)})" }))
        val cmp = Periods.comparable(p, d)
        val before = incomes(d, cmp).sumOf { it.amountPaise }
        change(total, before)?.let { c -> if (abs(c) >= 5) lines += if (c > 0) tr("That's %1\$s%% more than %2\$s.", c, cmp.label) else tr("That's %1\$s%% less than %2\$s.", -c, cmp.label) }
        return lines.joinToString(" ") to follow
    }

    private fun savings(d: AdvisorData, p: Period): Pair<String, List<Suggestion>> {
        val inc = incomes(d, p).sumOf { it.amountPaise }
        val out = spends(d, p).total()
        val follow = listOf(sTips(), Suggestion(tr("Make me a budget plan"), Query(Intent.BUDGET_PLAN)))
        if (inc <= 0) return tr("I don't see any income %1\$s, so I can't work out your savings. You spent %2\$s.", p.label, rupees(out)) to follow
        val saved = inc - out
        val lines = mutableListOf(
            if (saved >= 0) tr("You saved %1\$s %2\$s: %3\$s%% of the %4\$s you received.", rupees(saved), p.label, pct(saved, inc), rupees(inc))
            else tr("You spent %1\$s more than you received %2\$s (%3\$s in, %4\$s out).", rupees(-saved), p.label, rupees(inc), rupees(out))
        )
        val rate = pct(saved, inc)
        lines += when {
            rate >= 30 -> tr("That's an excellent savings rate. Consider putting the extra to work in an index fund or FD.")
            rate >= 20 -> tr("That's a healthy savings rate; 20%% or more is a good target.")
            rate >= 0 -> tr("Aim for at least 20%%: that would mean saving %1\$s more.", rupees(inc * 20 / 100 - saved))
            else -> tr("Spending more than you earn eats into your savings. Let's find where to cut.")
        }
        avgMonthlySavings(d)?.let { if (p.cycle != null) lines += tr("Your average over recent months is %1\$s a month.", rupees(it)) }
        return lines.joinToString(" ") to follow
    }

    private fun topCategories(d: AdvisorData, p: Period): Pair<String, List<Suggestion>> {
        val list = spends(d, p)
        if (list.isEmpty()) return tr("You didn't spend anything %1\$s.", p.label) to emptyList()
        val total = list.total()
        val cats = list.groupBy { it.category }.map { it.key to it.value.total() }.filter { it.second > 0 }.sortedByDescending { it.second }
        val lines = mutableListOf(tr("Where your money went %1\$s (%2\$s in total):", p.label, rupees(total)))
        cats.take(6).forEach { (c, v) -> lines += "• " + tr("%1\$s: %2\$s (%3\$s%%)", c.label(), rupees(v), pct(v, total)) }
        cats.firstOrNull()?.let { (c, v) -> if (pct(v, total) >= 40) lines += tr("%1\$s alone is %2\$s%% of your spending.", c.label(), pct(v, total)) }
        val top = cats.firstOrNull()?.first
        return lines.joinToString("\n") to listOfNotNull(
            top?.let { Suggestion(tr("More about %1\$s", it.label()), Query(Intent.SPEND, p, subject = Subject(category = it))) },
            sCompare(p, Subject()), sTips()
        )
    }

    private fun topMerchants(d: AdvisorData, p: Period, s: Subject): Pair<String, List<Suggestion>> {
        val list = spends(d, p, s)
        if (list.isEmpty()) return tr("You didn't spend anything%1\$s %2\$s.", s.phrase, p.label) to emptyList()
        val lines = mutableListOf(tr("Where you spent the most%1\$s %2\$s:", s.phrase, p.label))
        byMerchant(list).take(6).forEach { (name, v, n) ->
            lines += "• " + if (n == 1) tr("%1\$s: %2\$s", name, rupees(v)) else tr("%1\$s: %2\$s · %3\$s times", name, rupees(v), n)
        }
        return lines.joinToString("\n") to listOf(sLargest(p, s), sCompare(p, s), sTips())
    }

    private fun largest(d: AdvisorData, p: Period, s: Subject): Pair<String, List<Suggestion>> {
        val list = spends(d, p, s).sortedByDescending { it.ownSharePaise() }.take(5)
        if (list.isEmpty()) return tr("You didn't spend anything%1\$s %2\$s.", s.phrase, p.label) to emptyList()
        val lines = mutableListOf(tr("Your biggest payments%1\$s %2\$s:", s.phrase, p.label))
        list.forEach { lines += "• " + tr("%1\$s · %2\$s · %3\$s", rupees(it.ownSharePaise()), merchantName(it), date(it, d)) }
        return lines.joinToString("\n") to listOf(sUnusual(), sTopMerchants(p, s))
    }

    private fun count(d: AdvisorData, p: Period, s: Subject): Pair<String, List<Suggestion>> {
        val list = spends(d, p, s)
        if (list.isEmpty()) return tr("You didn't spend anything%1\$s %2\$s.", s.phrase, p.label) to emptyList()
        val total = list.total()
        val lines = mutableListOf(tr("You made %1\$s%2\$s %3\$s, %4\$s in total (about %5\$s each).", countText(list.size), s.phrase, p.label, rupees(total), rupees(total / list.size)))
        val days = p.elapsedDays(d.today)
        if (days >= 14 && list.size >= 2) {
            val perWeek = list.size * 7.0 / days
            val rate = if (perWeek >= 10 || perWeek % 1.0 < 0.05 || perWeek % 1.0 > 0.95) Math.round(perWeek).toString() else String.format(Locale.ROOT, "%.1f", perWeek)
            lines += tr("That's about %1\$s times a week.", rate)
        }
        return lines.joinToString(" ") to listOf(sCompare(p, s), sTips())
    }

    private fun average(d: AdvisorData, p: Period, s: Subject): Pair<String, List<Suggestion>> {
        val list = spends(d, p, s)
        if (list.isEmpty()) return tr("You didn't spend anything%1\$s %2\$s.", s.phrase, p.label) to emptyList()
        val total = list.total()
        val days = p.elapsedDays(d.today)
        val lines = mutableListOf(
            tr("You spend about %1\$s a day%2\$s %3\$s (%4\$s over %5\$s days).", rupees(total / days), s.phrase, p.label, rupees(total), days),
            tr("Each payment averages %1\$s.", rupees(total / list.size)),
        )
        val cycles = historyCycles(d)
        if (cycles.size >= 2) lines += tr("A typical month costs you about %1\$s%2\$s.", rupees(cycles.sumOf { cycleSpend(d, it, s) } / cycles.size), s.phrase)
        return lines.joinToString(" ") to listOf(sForecast(d), sCompare(p, s))
    }

    private fun list(d: AdvisorData, p: Period, s: Subject): Pair<String, List<Suggestion>> {
        val items = d.transactions.filter { d.dateOf(it) in p && (if (s.isEmpty) !it.isTransfer else it.isSpend && s.matches(it)) }
            .sortedByDescending { it.occurredAt }.take(6)
        if (items.isEmpty()) return tr("No payments%1\$s %2\$s.", s.phrase, p.label) to emptyList()
        val lines = mutableListOf(tr("Your latest payments%1\$s %2\$s:", s.phrase, p.label))
        items.forEach { t ->
            val sign = if (t.isIncome) "+" else "−"
            lines += "• " + tr("%1\$s · %2\$s · %3\$s", date(t, d), merchantName(t), sign + rupees(t.ownSharePaise()))
        }
        return lines.joinToString("\n") to listOf(Suggestion(tr("How much in total?"), Query(Intent.SPEND, p, subject = s)), sLargest(p, s))
    }

    private fun compare(d: AdvisorData, q: Query, p: Period): Pair<String, List<Suggestion>> {
        val s = q.subject
        val (a, b) = if (q.months.size >= 2) Periods.ofCycle(q.months[0], d.today) to Periods.ofCycle(q.months[1], d.today)
        else {
            val cur = q.period ?: Periods.ofCycle(d.focusCycle ?: d.currentCycle, d.today)
            cur to Periods.comparable(cur, d)
        }
        val ta = spends(d, a, s).total()
        val tb = spends(d, b, s).total()
        val diff = change(ta, tb)
        val how = when {
            diff == null -> tr("there's nothing to compare against")
            abs(diff) < 5 -> tr("about the same")
            diff > 0 -> tr("%1\$s%% more", diff)
            else -> tr("%1\$s%% less", -diff)
        }
        val lines = mutableListOf(tr("You spent %1\$s%2\$s %3\$s, compared with %4\$s %5\$s: %6\$s.", rupees(ta), s.phrase, a.label, rupees(tb), b.label, how))
        if (s.isEmpty) {
            val ca = spends(d, a).groupBy { it.category }.mapValues { it.value.total() }
            val cb = spends(d, b).groupBy { it.category }.mapValues { it.value.total() }
            val deltas = (ca.keys + cb.keys).map { it to (ca[it] ?: 0L) - (cb[it] ?: 0L) }.filter { abs(it.second) >= 20_000 }
            val up = deltas.filter { it.second > 0 }.sortedByDescending { it.second }.take(2)
            val down = deltas.filter { it.second < 0 }.sortedBy { it.second }.take(2)
            if (up.isNotEmpty()) lines += tr("Up the most: %1\$s.", joinAnd(up.map { "${it.first.label()} +${rupees(it.second)}" }))
            if (down.isNotEmpty()) lines += tr("Down the most: %1\$s.", joinAnd(down.map { "${it.first.label()} −${rupees(-it.second)}" }))
            val ia = incomes(d, a).sumOf { it.amountPaise }
            val ib = incomes(d, b).sumOf { it.amountPaise }
            if (ia > 0 || ib > 0) lines += tr("Income: %1\$s vs %2\$s.", rupees(ia), rupees(ib))
        }
        return lines.joinToString(" ") to listOf(sTopMerchants(a, s), sTips())
    }

    private fun weekday(d: AdvisorData, period: Period?, s: Subject): Pair<String, List<Suggestion>> {
        val p = period ?: Period(d.today.minusDays(89), d.today, tr("in the last %1\$s days", 90))
        val list = spends(d, p, s)
        if (list.size < 7) return tr("I need a few more weeks of spending to spot a weekly pattern.") to listOf(sTips())
        val from = maxOf(p.from, d.firstDate ?: p.from)
        val to = minOf(p.to, d.today)
        val dayCounts = DayOfWeek.entries.associateWith { 0 }.toMutableMap()
        var day = from
        while (!day.isAfter(to)) { dayCounts[day.dayOfWeek] = dayCounts.getValue(day.dayOfWeek) + 1; day = day.plusDays(1) }
        val sums = list.groupBy { d.dateOf(it).dayOfWeek }.mapValues { it.value.total() }
        val avg = DayOfWeek.entries.associateWith { (sums[it] ?: 0L) / dayCounts.getValue(it).coerceAtLeast(1) }
        val hi = avg.maxBy { it.value }
        val lo = avg.minBy { it.value }
        val weekend = (avg.getValue(DayOfWeek.SATURDAY) + avg.getValue(DayOfWeek.SUNDAY)) / 2
        val weekdays = DayOfWeek.entries.filter { it != DayOfWeek.SATURDAY && it != DayOfWeek.SUNDAY }.sumOf { avg.getValue(it) } / 5
        val lines = mutableListOf(
            tr("You spend the most on %1\$s (about %2\$s on average) and the least on %3\$s (%4\$s).", dayName(hi.key), rupees(hi.value), dayName(lo.key), rupees(lo.value)),
            tr("A weekend day costs you about %1\$s, against %2\$s on a weekday.", rupees(weekend), rupees(weekdays)),
        )
        if (weekdays > 0 && weekend > weekdays * 3 / 2) lines += tr("Weekends are where a fixed spending limit would help most.")
        return lines.joinToString(" ") to listOf(sTips(), sCategories(p))
    }

    private fun dayName(dw: DayOfWeek): String = tr(dw.name.lowercase().replaceFirstChar { it.titlecase(Locale.ROOT) })

    private fun summary(d: AdvisorData, p: Period): Pair<String, List<Suggestion>> {
        val out = spends(d, p).total()
        val inc = incomes(d, p).sumOf { it.amountPaise }
        if (out == 0L && inc == 0L) return tr("There's nothing recorded %1\$s yet. Import your SMS or add a payment and ask me again.", p.label) to emptyList()
        val lines = mutableListOf(tr("Here's %1\$s at a glance:", p.label))
        lines += "• " + tr("Spent %1\$s · received %2\$s", rupees(out), rupees(inc))
        if (inc > 0) lines += "• " + if (inc >= out) tr("Saved %1\$s (%2\$s%% of income)", rupees(inc - out), pct(inc - out, inc))
        else tr("Spent %1\$s more than you received", rupees(out - inc))
        spends(d, p).groupBy { it.category }.maxByOrNull { it.value.total() }?.let { (c, l) ->
            lines += "• " + tr("Biggest category: %1\$s, %2\$s (%3\$s%%)", c.label(), rupees(l.total()), pct(l.total(), out))
        }
        val cmp = Periods.comparable(p, d)
        if (d.firstDate != null && !cmp.to.isBefore(d.firstDate)) change(out, spends(d, cmp).total())?.let { c ->
            if (abs(c) >= 5) lines += "• " + if (c > 0) tr("Spending is %1\$s%% higher than %2\$s", c, cmp.label) else tr("Spending is %1\$s%% lower than %2\$s", -c, cmp.label)
        }
        if (p.cycle == d.currentCycle) {
            val f = forecast(d)
            if (f.enoughData && f.daysLeft > 0) lines += "• " + tr("On course to spend about %1\$s by month end", rupees(f.projected))
        }
        findings(d, p).firstOrNull { it.tone == Tone.ALERT || it.tone == Tone.WARN }?.let { lines += "• " + tr("Heads-up: %1\$s", it.body) }
        tips(d).firstOrNull()?.let { lines += "• " + tr("Tip: %1\$s", it.first) }
        return lines.joinToString("\n") to listOf(sCategories(p), sForecast(d), sTips())
    }

    // ── Unusual activity ──

    internal data class Finding(val emoji: String, val title: String, val body: String, val tone: Tone, val ask: Suggestion? = null)

    internal fun findings(d: AdvisorData, p: Period): List<Finding> {
        val out = mutableListOf<Finding>()
        val inPeriod = spends(d, p).sortedBy { it.occurredAt }

        // Possible double charges: same merchant, same amount, within 30 minutes
        inPeriod.filter { it.merchant != null }.groupBy { it.merchant!!.trim().lowercase() to it.amountPaise }.values.forEach { g ->
            g.zipWithNext().firstOrNull { (a, b) -> b.occurredAt - a.occurredAt <= 30 * 60_000L }?.let { (a, _) ->
                out += Finding("🔁", tr("Possible double charge"),
                    tr("%1\$s charged %2\$s twice within a few minutes on %3\$s. Check it isn't a duplicate.", merchantName(a), rupees(a.amountPaise), date(a, d)), Tone.ALERT)
            }
        }

        // Unusually big payments compared with the same category's history
        val historyFrom = p.from.minusDays(180)
        val history = d.transactions.filter { it.isSpend && d.dateOf(it).let { dt -> !dt.isBefore(historyFrom) && dt.isBefore(p.from) } }
        val catMedians = history.groupBy { it.category }.filter { it.value.size >= 5 }.mapValues { median(it.value.map { t -> t.ownSharePaise() }) }
        val knownMerchants = history.mapNotNull { it.merchant?.trim()?.lowercase() }.toSet()
        inPeriod.filter { t ->
            val amt = t.ownSharePaise()
            val med = catMedians[t.category]
            amt >= 1_00_000 && med != null && med > 0 && amt > med * 4
        }.sortedByDescending { it.ownSharePaise() }.take(2).forEach { t ->
            out += Finding("💸", tr("Unusually big payment"),
                tr("%1\$s at %2\$s on %3\$s is much bigger than your usual %4\$s payment (typically %5\$s).",
                    rupees(t.ownSharePaise()), merchantName(t), date(t, d), t.category.label(), rupees(catMedians.getValue(t.category))), Tone.WARN)
        }
        if (history.size >= 20) inPeriod.filter { t ->
            t.ownSharePaise() >= 2_00_000 && t.merchant != null && t.merchant.trim().lowercase() !in knownMerchants
        }.maxByOrNull { it.ownSharePaise() }?.let { t ->
            if (out.none { it.body.contains(merchantName(t)) })
                out += Finding("🆕", tr("New place, big amount"), tr("First payment to %1\$s: %2\$s on %3\$s.", merchantName(t), rupees(t.ownSharePaise()), date(t, d)), Tone.INFO)
        }

        // Category running well above normal (compared at the same point of the month)
        if (p.cycle != null) {
            val dayN = p.elapsedDays(d.today)
            val prior = (1..3).map { p.cycle.minusMonths(it.toLong()) }.filter { d.firstDate != null && !BillingCycle.startDate(it).isBefore(d.firstDate) }
            if (prior.isNotEmpty()) {
                val now = inPeriod.groupBy { it.category }.mapValues { it.value.total() }
                now.forEach { (c, v) ->
                    val usual = prior.sumOf { cycleSpend(d, it, Subject(category = c), dayN) } / prior.size
                    if (v - usual >= 1_00_000 && v >= usual * 3 / 2) {
                        val body = if (usual < 10_000) tr("%1\$s: %2\$s so far, when you usually spend next to nothing on it by this point.", c.label(), rupees(v))
                        else tr("%1\$s spending is %2\$s%% above normal: %3\$s against about %4\$s by this point in a usual month.", c.label(), pct(v - usual, usual), rupees(v), rupees(usual))
                        out += Finding("📈", tr("%1\$s is running high", c.label()), body,
                            Tone.WARN, Suggestion(tr("More about %1\$s", c.label()), Query(Intent.SPEND, p, subject = Subject(category = c))))
                    }
                }
            }
        }

        // Budgets
        if (p.cycle == d.currentCycle) {
            BudgetMath.statuses(d.budgets, d.transactions, d.currentCycle, d.zone).forEach { st ->
                when {
                    st.spentPaise > st.limitPaise -> out += Finding("🚨", tr("%1\$s budget exceeded", st.category.label()),
                        tr("%1\$s is %2\$s over its %3\$s budget.", st.category.label(), rupees(st.spentPaise - st.limitPaise), rupees(st.limitPaise)), Tone.ALERT)
                    st.spentPaise * 100 >= st.limitPaise * 80 -> out += Finding("⚠️", tr("%1\$s budget nearly used", st.category.label()),
                        tr("%1\$s has used %2\$s%% of its %3\$s budget, with %4\$s days to go.", st.category.label(), pct(st.spentPaise, st.limitPaise), rupees(st.limitPaise), BillingCycle.daysLeft(d.currentCycle)), Tone.WARN)
                }
            }
        }

        // Late-night spending
        val late = inPeriod.filter { Instant.ofEpochMilli(it.occurredAt).atZone(d.zone).hour.let { h -> h >= 23 || h < 4 } }
        if (late.size >= 3) out += Finding("🌙", tr("Late-night spending"), tr("%1\$s purchases after 11pm, worth %2\$s.", late.size, rupees(late.total())), Tone.INFO)

        return out.sortedBy { it.tone.ordinal }
    }

    private fun unusual(d: AdvisorData, p: Period): Pair<String, List<Suggestion>> {
        val f = findings(d, p)
        if (f.isEmpty()) return tr("Nothing looks unusual %1\$s: no double charges, no unusually big payments, and your categories are close to normal.", p.label) to listOf(sTips(), sForecast(d))
        val lines = mutableListOf(tr("Here's what stands out %1\$s:", p.label))
        f.take(5).forEach { lines += "${it.emoji} ${it.body}" }
        return lines.joinToString("\n") to (f.mapNotNull { it.ask } + listOf(sLargest(p, Subject()), sTips()))
    }

    // ── Saving tips ──

    /** Personal tips with the monthly saving each could make, biggest first. */
    internal fun tips(d: AdvisorData): List<Pair<String, Long>> {
        val last30 = Period(d.today.minusDays(29), d.today, tr("in the last %1\$s days", 30))
        val recent = spends(d, last30)
        if (recent.isEmpty()) return emptyList()
        val out = mutableListOf<Pair<String, Long>>()

        val delivery = recent.filter { t -> t.category == Category.FOOD && deliveryWords.any { Words.has(t.merchant.orEmpty().lowercase(), it) } }
        val food = delivery.ifEmpty { recent.filter { it.category == Category.FOOD } }
        if (food.size >= 6) {
            val save = food.total() / 3
            out += (if (delivery.isNotEmpty()) tr("You ordered food %1\$s times in the last 30 days (%2\$s). Cooking instead of 1 in 3 orders would save about %3\$s a month.", food.size, rupees(food.total()), rupees(save))
            else tr("You ate out %1\$s times in the last 30 days (%2\$s). Swapping 1 in 3 for home food would save about %3\$s a month.", food.size, rupees(food.total()), rupees(save))) to save
        }

        val small = recent.filter { it.ownSharePaise() < 20_000 && it.category != Category.BILLS }
        if (small.size >= 15) {
            val save = small.total() / 4
            out += tr("%1\$s small purchases under ₹200 added up to %2\$s in the last 30 days. Cutting a quarter of them saves about %3\$s a month.", small.size, rupees(small.total()), rupees(save)) to save
        }

        // Categories running above their usual level
        val first = d.firstDate
        if (first != null && !first.isAfter(d.today.minusDays(75))) {
            val baseFrom = maxOf(first, d.today.minusDays(119))
            val baseMonths = ((d.today.minusDays(30).toEpochDay() - baseFrom.toEpochDay() + 1) / 30.0).coerceAtLeast(1.0)
            val base = spends(d, Period(baseFrom, d.today.minusDays(30), "")).groupBy { it.category }.mapValues { (it.value.total() / baseMonths).toLong() }
            recent.groupBy { it.category }.mapValues { it.value.total() }.forEach { (c, v) ->
                val usual = base[c] ?: return@forEach
                if (c != Category.INVESTMENT && usual > 0 && v - usual >= 50_000 && v >= usual * 5 / 4)
                    out += tr("%1\$s is running above your usual (%2\$s in the last 30 days against about %3\$s a month). Getting back to normal saves %4\$s.", c.label(), rupees(v), rupees(usual), rupees(v - usual)) to (v - usual)
            }
        }

        val subs = d.recurring.filter { it.category == Category.ENTERTAINMENT || it.category == Category.OTHER || it.category == Category.SHOPPING }
        if (subs.size >= 2) {
            val monthly = subs.sumOf { it.typicalAmountPaise * 30 / it.intervalDays.coerceAtLeast(1) }
            if (monthly >= 30_000) out += tr("You pay %1\$s a month for %2\$s (%3\$s). Cancelling one you rarely use saves up to %4\$s a month.",
                rupees(monthly), joinAnd(subs.take(4).map { it.merchant }), tr("%1\$s subscriptions", subs.size), rupees(subs.maxOf { it.typicalAmountPaise * 30 / it.intervalDays.coerceAtLeast(1) })) to subs.minOf { it.typicalAmountPaise * 30 / it.intervalDays.coerceAtLeast(1) }
        }

        val shopping = recent.filter { it.category == Category.SHOPPING }
        if (shopping.size >= 5) {
            val save = shopping.total() / 5
            out += tr("%1\$s shopping orders in 30 days (%2\$s). Try a 48-hour wait before buying anything you don't need today; it typically cuts about %3\$s a month.", shopping.size, rupees(shopping.total()), rupees(save)) to save
        }

        val weekend = recent.filter { d.dateOf(it).dayOfWeek.let { w -> w == DayOfWeek.SATURDAY || w == DayOfWeek.SUNDAY } }
        val share = pct(weekend.total(), recent.total())
        if (share >= 45 && weekend.total() >= 1_00_000) {
            val save = weekend.total() * 15 / 100
            out += tr("%1\$s%% of your spending happens at weekends. Setting a fixed weekend amount could save about %2\$s a month.", share, rupees(save)) to save
        }
        return out.sortedByDescending { it.second }
    }

    private fun saveTips(d: AdvisorData): Pair<String, List<Suggestion>> {
        val t = tips(d).take(4)
        val follow = listOf(Suggestion(tr("Make me a budget plan"), Query(Intent.BUDGET_PLAN)), Suggestion(tr("Show my subscriptions"), Query(Intent.SUBSCRIPTIONS)), sForecast(d))
        if (t.isEmpty()) return tr("Your spending looks lean already; I couldn't find an obvious place to cut. One habit that always helps: move your savings to a separate account on salary day, before you start spending.") to follow
        val lines = mutableListOf(tr("Here's where you could save, based on your last 30 days:"))
        t.forEachIndexed { i, (text, _) -> lines += "${i + 1}. $text" }
        val total = t.sumOf { it.second }
        lines += tr("Together that's about %1\$s a month, or %2\$s a year.", rupees(total), rupees(total * 12))
        return lines.joinToString("\n") to follow
    }

    // ── Subscriptions ──

    private fun subscriptions(d: AdvisorData, s: Subject): Pair<String, List<Suggestion>> {
        val rec = d.recurring.filter { it.intervalDays >= 6 && (s.merchantToken == null || s.matches(it)) }
        if (rec.isEmpty()) return tr("I haven't spotted any repeating payments yet. They show up once the same payment has repeated a couple of times.") to listOf(sTips())
        val monthly = rec.sumOf { it.typicalAmountPaise * 30 / it.intervalDays.coerceAtLeast(1) }
        val lines = mutableListOf(tr("You have %1\$s repeating payments, about %2\$s a month (%3\$s a year):", rec.size, rupees(monthly), rupees(monthly * 12)))
        rec.sortedBy { it.nextExpectedAt }.take(8).forEach { r ->
            val next = Instant.ofEpochMilli(r.nextExpectedAt).atZone(d.zone).toLocalDate().format(dayFmt)
            lines += "• " + tr("%1\$s: %2\$s · %3\$s · next around %4\$s", r.merchant, rupees(r.typicalAmountPaise), r.frequencyLabel, next)
        }
        priceRises(d).forEach { lines += "⚠️ $it" }
        val weekMillis = d.now + 7 * DAY
        val dueSoon = rec.filter { it.nextExpectedAt in d.now..weekMillis }
        if (dueSoon.isNotEmpty()) lines += tr("Due in the next 7 days: %1\$s.", rupees(dueSoon.sumOf { it.typicalAmountPaise }))
        return lines.joinToString("\n") to listOf(sTips(), sForecast(d))
    }

    private fun priceRises(d: AdvisorData): List<String> = d.recurring.filter { it.intervalDays >= 25 }.mapNotNull { r ->
        val paid = d.transactions.filter { it.isSpend && it.merchant?.trim().equals(r.merchant, ignoreCase = true) }.sortedBy { it.occurredAt }
        if (paid.size < 2) return@mapNotNull null
        val last = paid.last().amountPaise
        val before = paid[paid.size - 2].amountPaise
        if (last > before * 105 / 100 && last - before >= 1_000) tr("%1\$s went up from %2\$s to %3\$s.", r.merchant, rupees(before), rupees(last)) else null
    }

    // ── Budget plan ──

    private fun budgetPlan(d: AdvisorData): Pair<String, List<Suggestion>> {
        val cycles = historyCycles(d)
        val lines = mutableListOf<String>()
        val follow = listOf(sTips(), sForecast(d))
        val basis: Map<Category, Long>
        val months: Int
        if (cycles.isNotEmpty()) {
            months = cycles.size
            basis = cycles.flatMap { ym -> spends(d, Periods.ofCycle(ym, d.today)) }.groupBy { it.category }.mapValues { it.value.total() / cycles.size }
        } else {
            val f = forecast(d)
            if (!f.enoughData) return tr("I need about a month of spending to build a plan around your habits. Meanwhile, the 50/30/20 rule is a good start: 50%% on needs, 30%% on wants, 20%% saved.") to follow
            months = 0
            val now = spends(d, Periods.ofCycle(d.currentCycle, d.today)).groupBy { it.category }.mapValues { it.value.total() }
            val total = now.values.sum().coerceAtLeast(1)
            basis = now.mapValues { it.value * f.projected / total }
        }
        val income = avgMonthlyIncome(d).takeIf { it > 0 } ?: incomes(d, Periods.ofCycle(d.currentCycle, d.today)).sumOf { it.amountPaise }
        val needs = setOf(Category.BILLS, Category.GROCERIES, Category.HEALTH, Category.TRAVEL, Category.FUEL, Category.RENT,
            Category.EDUCATION, Category.INSURANCE, Category.LOAN_EMI, Category.TAXES, Category.FEES)
        val invested = basis[Category.INVESTMENT] ?: 0L
        val spendBasis = basis.filterKeys { it != Category.INVESTMENT && it != Category.INCOME && it != Category.TRANSFER && it != Category.REFUND }.filterValues { it > 0 }
        if (spendBasis.isEmpty()) return tr("I don't have enough spending history yet to suggest a plan.") to follow
        val needTotal = spendBasis.filterKeys { it in needs }.values.sum()
        val wantTotal = spendBasis.filterKeys { it !in needs }.values.sum()
        val target = if (income > 0) income * 80 / 100 else (needTotal + wantTotal) * 90 / 100
        val factor = when {
            wantTotal == 0L -> 1.0
            else -> ((target - needTotal).toDouble() / wantTotal).coerceIn(0.7, 1.0)
        }
        val plan = spendBasis.mapValues { (c, v) -> roundUp(if (c in needs) v else (v * factor).toLong()) }.toList().sortedByDescending { it.second }
        val planTotal = plan.sumOf { it.second }
        lines += if (months > 0 && income > 0) tr("Based on your last %1\$s months (income about %2\$s a month), here's a plan:", months, rupees(income))
        else if (months > 0) tr("Based on your last %1\$s months of spending, here's a plan:", months)
        else tr("Based on this month so far, here's a starting plan:")
        plan.take(8).forEach { (c, v) ->
            val was = spendBasis.getValue(c)
            lines += "• " + if (v < was * 97 / 100) tr("%1\$s: %2\$s (now about %3\$s)", c.label(), rupees(v), rupees(was)) else tr("%1\$s: %2\$s", c.label(), rupees(v))
        }
        lines += if (income > 0) tr("Total %1\$s a month, which saves about %2\$s (%3\$s%% of income).", rupees(planTotal), rupees(income - planTotal), pct(income - planTotal, income))
        else tr("Total %1\$s a month.", rupees(planTotal))
        if (invested > 0) lines += tr("Plus the %1\$s a month you already invest.", rupees(invested))
        if (d.budgets.isNotEmpty()) {
            lines += tr("Your budgets this month:")
            BudgetMath.statuses(d.budgets, d.transactions, d.currentCycle, d.zone).forEach { st ->
                lines += "• " + tr("%1\$s: %2\$s of %3\$s (%4\$s%%)", st.category.label(), rupees(st.spentPaise), rupees(st.limitPaise), pct(st.spentPaise, st.limitPaise))
            }
        } else lines += tr("You can set these as budgets in Plan, and I'll warn you at 80%% and 100%%.")
        return lines.joinToString("\n") to follow
    }

    private fun roundUp(paise: Long): Long {
        val step = if (paise < 5_00_000) 10_000L else 50_000L
        return ((paise + step - 1) / step) * step
    }

    // ── Goals ──

    private fun goals(d: AdvisorData): Pair<String, List<Suggestion>> {
        if (d.goals.isEmpty()) return tr("You haven't set any savings goals yet. Add one in Plan → Savings goals, and I'll tell you whether you're on track.") to listOf(sTips())
        val avgSave = avgMonthlySavings(d)
        val lines = mutableListOf(tr("Your savings goals:"))
        d.goals.forEach { g ->
            val pctDone = pct(g.savedPaise, g.targetPaise)
            val need = GoalMath.monthlyNeeded(g.targetPaise, g.savedPaise, g.deadline, d.now)
            lines += "• " + when {
                g.savedPaise >= g.targetPaise -> tr("%1\$s: reached! 🎉", g.name)
                need == null -> tr("%1\$s: %2\$s of %3\$s (%4\$s%%)", g.name, rupees(g.savedPaise), rupees(g.targetPaise), pctDone)
                avgSave != null && avgSave >= need -> tr("%1\$s: %2\$s%% done. Needs %3\$s a month; you usually save %4\$s, so you're on track.", g.name, pctDone, rupees(need), rupees(avgSave))
                avgSave != null -> tr("%1\$s: %2\$s%% done. Needs %3\$s a month but you usually save %4\$s, so it may run late.", g.name, pctDone, rupees(need), rupees(avgSave.coerceAtLeast(0)))
                else -> tr("%1\$s: %2\$s%% done. Needs %3\$s a month.", g.name, pctDone, rupees(need))
            }
        }
        return lines.joinToString("\n") to listOf(sTips(), Suggestion(tr("How much did I save?"), Query(Intent.SAVINGS, Periods.ofCycle(d.currentCycle.minusMonths(1), d.today))))
    }

    // ── Tax ──

    private fun tax(d: AdvisorData): Pair<String, List<Suggestion>> {
        val fyStart = LocalDate.of(if (d.today.monthValue >= 4) d.today.year else d.today.year - 1, 4, 1)
        val fy = Period(fyStart, fyStart.plusYears(1).minusDays(1), "")
        val fySpends = spends(d, fy)
        val invested = fySpends.filter { it.category == Category.INVESTMENT }.total()
        val insurance = fySpends.filter { t -> insuranceWords.any { Words.has(t.merchant.orEmpty().lowercase(), it) } }.total()
        val lines = mutableListOf(tr("From what I can see this financial year (since %1\$s):", fyStart.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale("en", "IN")))))
        lines += "• " + if (invested > 0) tr("Investments: %1\$s. Eligible ones (ELSS, PPF, EPF, life insurance) count towards the ₹1.5 lakh limit under 80C.", rupees(invested))
        else tr("No investments recorded yet. ELSS, PPF or EPF contributions count towards the ₹1.5 lakh limit under 80C.")
        lines += "• " + if (insurance > 0) tr("Insurance payments: %1\$s. Health insurance premiums can be claimed under 80D.", rupees(insurance))
        else tr("No health insurance payments found. A policy protects you and its premium can be claimed under 80D.")
        lines += "• " + tr("NPS gives an extra ₹50,000 deduction under 80CCD(1B).")
        lines += tr("These deductions apply under the old tax regime only; the new regime has lower rates but no 80C/80D. Check which suits you, and confirm current limits, before investing just to save tax.")
        return lines.joinToString("\n") to listOf(Suggestion(tr("How much did I save?"), Query(Intent.SAVINGS, Periods.ofCycle(d.currentCycle, d.today))), sTips())
    }

    // ── Small talk ──

    private fun firstName(d: AdvisorData) = d.userName?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotBlank() }

    private fun greeting(d: AdvisorData): Pair<String, List<Suggestion>> {
        val name = firstName(d)
        val f = forecast(d)
        val hello = if (name != null) tr("Hi %1\$s! 👋", name) else tr("Hi! 👋")
        val body = if (f.spentSoFar > 0) tr("You've spent %1\$s so far this month. Ask me anything about your money: totals, trends, forecasts or where to save.", rupees(f.spentSoFar))
        else tr("Ask me anything about your money: totals, trends, forecasts or where to save.")
        return "$hello $body" to starterSuggestions(d)
    }

    private fun help(): String = listOf(
        tr("I work entirely on your phone, so your data never leaves it. Try asking:"),
        "• " + tr("How much did I spend on food last month?"),
        "• " + tr("How many times did I order from Swiggy?"),
        "• " + tr("Compare this month with last month"),
        "• " + tr("Will I stay within budget?"),
        "• " + tr("Can I afford ₹20,000?"),
        "• " + tr("Anything unusual?"),
        "• " + tr("Where can I save?"),
        "• " + tr("Which day do I spend the most?"),
        "• " + tr("Make me a budget plan"),
        "• " + tr("Show my subscriptions"),
    ).joinToString("\n")

    private fun unknown(d: AdvisorData, p: Period): Pair<String, List<Suggestion>> {
        val out = spends(d, p).total()
        val start = tr("I didn't quite catch that. I can answer questions about your spending, income, budgets, subscriptions and savings.")
        val extra = if (out > 0) " " + tr("For example, you've spent %1\$s %2\$s.", rupees(out), p.label) else ""
        return start + extra to starterSuggestions(d)
    }

    // ── Insight feed for the Analytics screen ──

    fun insights(d: AdvisorData): List<SmartInsight> {
        val cycle = d.focusCycle ?: d.currentCycle
        val p = Periods.ofCycle(cycle, d.today)
        val out = mutableListOf<SmartInsight>()
        if (cycle == d.currentCycle) {
            val f = forecast(d)
            val budget = d.overallBudgetPaise
            val income = incomes(d, p).sumOf { it.amountPaise }.takeIf { it > 0 } ?: avgMonthlyIncome(d)
            if (f.enoughData && f.daysLeft > 0 && f.spentSoFar > 0) {
                val ask = sForecast(d)
                out += when {
                    budget != null && f.spentSoFar > budget -> SmartInsight("🚨", tr("Over budget"),
                        tr("You've spent %1\$s, which is %2\$s over your %3\$s budget, with %4\$s days to go.", rupees(f.spentSoFar), rupees(f.spentSoFar - budget), rupees(budget), f.daysLeft), Tone.ALERT, ask)
                    budget != null && f.projected > budget -> SmartInsight("📉", tr("Heading over budget"),
                        tr("On course to spend %1\$s against your %2\$s budget. Keep to about %3\$s a day to stay within it.", rupees(f.projected), rupees(budget),
                            rupees((budget - f.spentSoFar - f.upcoming).coerceAtLeast(0) / f.daysLeft.coerceAtLeast(1))), Tone.WARN, ask)
                    budget != null -> SmartInsight("✅", tr("On track"), tr("On course to spend %1\$s, within your %2\$s budget.", rupees(f.projected), rupees(budget)), Tone.GOOD, ask)
                    income > 0 && f.projected > income -> SmartInsight("🚨", tr("Spending more than you earn"),
                        tr("On course to spend %1\$s this month against income of about %2\$s.", rupees(f.projected), rupees(income)), Tone.ALERT, ask)
                    else -> SmartInsight("🔮", tr("Month-end forecast"), tr("On course to spend about %1\$s by month end (%2\$s so far).", rupees(f.projected), rupees(f.spentSoFar)), Tone.INFO, ask)
                }
            }
            d.recurring.filter { it.nextExpectedAt in d.now..(d.now + 3 * DAY) }.maxByOrNull { it.typicalAmountPaise }?.let { r ->
                out += SmartInsight("📅", tr("Coming up"), tr("%1\$s of about %2\$s is due around %3\$s.", r.merchant, rupees(r.typicalAmountPaise),
                    Instant.ofEpochMilli(r.nextExpectedAt).atZone(d.zone).toLocalDate().format(dayFmt)), Tone.INFO, Suggestion(tr("Show my subscriptions"), Query(Intent.SUBSCRIPTIONS)))
            }
        }
        findings(d, p).forEach { out += SmartInsight(it.emoji, it.title, it.body, it.tone, it.ask ?: Suggestion(tr("Anything unusual?"), Query(Intent.UNUSUAL, p))) }
        priceRises(d).firstOrNull()?.let { out += SmartInsight("💹", tr("Price went up"), it, Tone.WARN, Suggestion(tr("Show my subscriptions"), Query(Intent.SUBSCRIPTIONS))) }
        tips(d).firstOrNull()?.let { (text, _) -> out += SmartInsight("💡", tr("Easy saving"), text, Tone.INFO, sTips()) }

        val inc = incomes(d, p).sumOf { it.amountPaise }
        val spent = spends(d, p).total()
        if (inc > 0 && spent > 0) {
            val rate = pct(inc - spent, inc)
            if (rate >= 30) out += SmartInsight("🏆", tr("Great saving"), tr("You've kept %1\$s%% of your income %2\$s.", rate, p.label), Tone.GOOD, Suggestion(tr("How much did I save?"), Query(Intent.SAVINGS, p)))
        }
        val days = p.elapsedDays(d.today)
        val spendDays = spends(d, p).map { d.dateOf(it) }.toSet().size
        if (days >= 7 && days - spendDays >= 3 && cycle == d.currentCycle)
            out += SmartInsight("🌱", tr("No-spend days"), tr("%1\$s days without spending anything %2\$s. Nice!", days - spendDays, p.label), Tone.GOOD)

        return out.distinctBy { it.body }.sortedBy { it.tone.ordinal }.take(4)
    }
}
