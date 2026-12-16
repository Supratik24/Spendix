package com.smartspend.ai.sms

import com.smartspend.ai.data.*
import com.smartspend.ai.domain.AccountsAnalyzer
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

object FinancialSmsParser {

    private val mandateIgnoreRegex = Regex(
        "\\b(?:" +
            "statement\\s+generated|credit\\s+card\\s+statement|card\\s+statement|" +
            "amt\\s+due\\b|amount\\s+due\\b|amount\\s+payable\\b|" +
            "total\\s+outstanding\\b|outstanding\\s+dues\\b|" +
            "minimum\\s+(?:amount\\s+)?due\\b|min(?:imum)?\\s+due\\b|" +
            "payment\\s+due\\s+(?:date|on\\b|by\\b|reminder)|" +
            "bill\\s+(?:generated|is\\s+ready|payment\\s+due)|" +
            "is\\s+due\\s+on\\s+\\d|" +
            "due\\s+on\\s+(?:the\\s+)?\\d{1,2}|" +
            "for\\s+your\\s+\\w+\\s+(?:capital\\s+)?loan\\b|" +
            "loan\\s+a\\/c\\s+for\\s+(?:month|the\\s+month|emi)|" +
            "your\\s+(?:loan|emi)\\s+payment\\s+(?:of|for)\\s+(?:rs|inr)|" +
            "nach\\s+mandate|e-?mandate\\b|" +
            "mandate\\s+(?:created|registered|success|cancelled|rejected|activated)|" +
            "auto-?debit\\s+(?:set\\s+up|scheduled|created|cancelled|registered|activated|date\\b)|" +
            "autopay\\s+(?:set\\s+up|registered|scheduled|activated|enabled)|" +
            "standing\\s+instruction\\s+(?:registered|set|created|cancelled|paused|revoked)|" +
            "nach\\s+(?:registered|created|activated)|" +
            "si\\s+(?:registered|created|activated|cancelled|paused|revoked)|" +
            "registered\\s+(?:for|with)\\s+(?:nach|autopay|auto-?pay|ecs)|" +
            "emi\\s+(?:due\\b|reminder\\b|bounced\\b|scheduled\\b)|" +
            "your\\s+emi\\s+is\\s+due|your\\s+loan\\s+is\\s+due|" +
            "loan\\s+(?:emi|instalment|installment|amount)\\b|" +
            "emi\\s+of\\s+(?:rs\\.?|inr|₹)|" +
            "emi\\s+for\\s+(?:rs\\.?|inr|₹|the\\s+month)|" +
            "your\\s+emi\\s+(?:of|for)|" +
            "as\\s+per\\s+(?:nach|ecs|mandate|standing\\s+instruction)|" +
            "nach\\s+(?:debit|payment|executed|processed|debited)|" +
            "ecs\\s+(?:debit|payment|executed|processed|debited)|" +
            "auto.?debit\\s+(?:reminder|scheduled|upcoming|due|failed|bounced|declined)|" +
            "maintain\\s+(?:enough|sufficient)\\s+balance|" +
            "avoid\\s+bounce\\s+charges|bounce\\s+charges|" +
            "pre-?approved\\s+(?:loan|credit\\s+line|offer)|" +
            "loan\\s+(?:offer\\b|pre-?approved|eligib)|" +
            "get\\s+(?:instant\\s+)?(?:loan|credit)\\s+of\\b|" +
            "credit\\s+line\\s+(?:of|up\\s+to)\\b|" +
            "check\\s+your\\s+ledger|please\\s+check\\s+(?:your\\s+)?ledger|" +
            "credited\\s+to\\s+your\\s+(?:loan|ledger|flexi|od)|" +
            "debited\\s+from\\s+your\\s+(?:loan|ledger|flexi|od)|" +
            "for\\s+\\d{5,12}[,.]\\s*(?:rs|inr)|" +
            "your\\s+(?:flexi|od|overdraft)\\s+(?:account|a\\/c)|" +
            "dishonoured\\b|insufficient\\s+(?:funds|balance)|" +
            "low\\s+balance\\s+(?:alert|notification)|" +
            "account\\s+statement\\s+for\\b" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val promoFooterIfNoDebitRegex = Regex(
        "\\b(?:" +
            "guaranteed\\s+visa|lifetime\\s+free\\s+visa|" +
            "visa\\s+(?:are\\s+live|now\\s+live|launched\\b)|" +
            "zero\\s+forex\\s+(?:markup|fee|charges)|" +
            "reward\\s+points\\s+(?:earned|added|redeemed)|" +
            "bonus\\s+(?:points\\b|cashback\\b|reward\\b)|" +
            "exclusive\\s+(?:offer|deal)\\s+for\\s+you|" +
            "flash\\s+sale|limited\\s+time\\s+offer|today\\s+only\\b|" +
            "special\\s+offer\\s+for\\s+you|" +
            "click\\s+(?:here|below)\\s+to\\s+(?:claim|avail|redeem|win)|" +
            "refer\\s+and\\s+earn|refer\\s+a\\s+friend|" +
            "upgrade\\s+now\\b|upgrade\\s+your\\s+plan\\b|" +
            "free\\s+(?:subscription|membership|trial)\\s+(?:for|of)|" +
            "pre-?approved\\s+for\\s+(?:an?\\s+)?(?:exclusive|special)|" +
            "introductory\\s+(?:offer|credit|cashback)" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val promotionalIgnoreRegex = Regex(
        "\\b(?:" +
            "lucky\\s+draw|lottery\\b|won\\s+(?:a\\s+)?prize|" +
            "promotional\\s+(?:credit|offer|cashback)|" +
            "giva\\s*coins?|givacoins?|" +
            "supercoins?|super\\s+coins?|" +
            "tataclq\\s+(?:coins?|credits?|cash)|tatacl\\s+(?:coins?|credits?)|" +
            "myntra\\s+(?:credits?|cash|wallet\\s+credits?)|" +
            "dominos?\\s+(?:points?|rewards?|loyalty\\s+points?)|" +
            "loyalty\\s+(?:points?|credits?|coins?)\\s+(?:added|earned|credited)|" +
            "reward\\s+coins?\\s+(?:added|earned|credited)|" +
            "earned\\s+\\d+\\s+(?:coins?|points?|credits?)|" +
            "won\\s+\\d+\\s+(?:coins?|points?|credits?)|" +
            "promo\\s+(?:credit|cashback|offer|code)|" +
            "welcome\\s+(?:bonus|credit|cashback|offer)|" +
            "sign-?up\\s+(?:bonus|credit|offer)" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val bnplSenders = setOf(
        "lazypay", "simplbank", "zestmoney", "sliceit",
        "unicards", "kreditbee", "earlysal", "paytmlater", "olamoney", "mobikwik"
    )
    private val promoSenders = setOf(
        "giva", "tataclq", "tatacl", "myntra", "dominos", "ajio", "nykaa", "meesho"
    )

    private val otpRegex = Regex(
        "\\b(?:is your (?:login |secret |verification )?otp|one time password|" +
        "verification code|secret otp|do not share.*password|" +
        "login code|authorization code)\\b",
        RegexOption.IGNORE_CASE
    )

    private val strongCreditRegex = Regex(
        "\\b(?:" +
            "credited\\b|" +
            "credit\\s+(?:of|rs\\.?|inr)\\b|" +
            "cr\\s+(?:rs\\.?|inr)|" +
            "neft\\s+cr(?:edit)?\\b|" +
            "imps\\s+cr(?:edit)?\\b|" +
            "rtgs\\s+cr(?:edit)?\\b|" +
            "received\\s+(?:from|in\\s+your|into|by)|" +
            "money\\s+(?:received|added\\s+to)|" +
            "amount\\s+(?:received|added\\s+to)|" +
            "deposited\\s+(?:in|into)|" +
            "salary\\s+(?:credited|received)|" +
            "payroll\\s+credited|" +
            "refund(?:ed)?\\s*(?:of|to|in|credited|processed|initiated|received)|" +
            "refund\\s+of\\b|refund\\s+received\\b|" +
            "cashback\\s+(?:of|added|credited|received)|" +
            "revers(?:al|ed?)\\s+(?:of|to|credited)|" +
            "credited\\s+back|" +
            "amount\\s+added\\s+to\\b" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val strongDebitRegex = Regex(
        "\\b(?:" +
            "for\\s+(?:a\\s+)?(?:txn|trxn|transaction|purchase)\\s+of\\s+(?:rs\\.?|inr|₹)|" +
            "debited\\b|" +
            "debit\\s+(?:of|rs\\.?|inr|₹)\\b|" +
            "dr\\s+(?:rs\\.?|inr|₹)|" +
            "neft\\s+dr(?:ebit)?\\b|" +
            "imps\\s+dr(?:ebit)?\\b|" +
            "rtgs\\s+dr(?:ebit)?\\b|" +
            "spent\\s+(?:at|on|in|for|using|via|from|rs\\.?|inr|₹)|" +
            "paid\\s+(?:to|at|for|via|using|on|rs\\.?|inr|₹)|" +
            "purchase(?:d)?\\s+(?:at|of|worth|via|on)|" +
            "swiped\\s+(?:at|on|for)|" +
            "(?:has|have|was)\\s+been\\s+used\\b|" +
            "used\\s+(?:at|on\\s+(?:your\\s+)?card_instrument|on\\s+your\\b|for\\s+(?:a\\s+)?(?:txn|trxn|transaction|purchase|rs\\.?|inr|₹))|" +
            "using\\s+(?:your\\s+)?(?:[a-z]+\\s+){0,4}(?:card_instrument|card)(?:\\s+(?:no\\.?|ending|x+|\\*+)[a-z0-9*x]+)*\\s+for\\s+(?:a\\s+)?(?:(?:txn|trxn|transaction)\\s+of\\s+)?(?:rs\\.?|inr|₹)|" +
            "(?:been\\s+)?charged\\s+(?:with|on|to|for|at|rs\\.?|inr|₹)|" +
            "payment\\s+(?:of|to|towards)\\s+(?:rs\\.?|inr|₹|\\d)|" +
            "sent\\s+to|" +
            "transferred\\s+to|transfer\\s+to|" +
            "transfer\\s+of\\s+(?:rs\\.?|inr|₹)|" +
            "(?:trxn|transaction|txn)\\s+(?:of|amt|amount|for)\\s+(?:rs\\.?|inr|₹)|" +
            "auth(?:orized|orised)\\s+(?:for|of)\\s+(?:rs\\.?|inr|₹)|" +
            "withdrawn\\s+(?:from|at)|cash\\s+withdrawal|" +
            "deducted\\s+(?:from|for|on|via)\\b" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )

    private val sentAmountRegex = Regex("\\bsent\\s+(?:rs\\.?|inr|₹)\\s*[0-9]", RegexOption.IGNORE_CASE)

    private val balanceSectionRegex = Regex(
        "\\b(?:available\\s*balance|avail(?:able)?\\.?\\s*bal(?:ance)?|avl\\.?\\s*bal|avbl\\.?\\s*bal(?:ance)?|" +
        "a\\/c\\s*bal|acct\\s*bal|bal(?:ance)?\\s*:|total\\s*bal|clear\\s*bal|" +
        "ledger\\s*bal|credit\\s*limit|avbl\\.?\\s*l(?:i)?m(?:i)?t|avl\\.?\\s*l(?:i)?m(?:i)?t|available\\s*l(?:i)?m(?:i)?t)[^.]*",
        RegexOption.IGNORE_CASE
    )

    private val amtCurrencyPrefix = Regex(
        "(?:Rs\\.?|INR\\.?|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val amtCurrencyPrefixPaise = Regex(
        "(?:Rs\\.|INR\\.|₹)\\s*\\.\\s*([0-9]{1,2})(?![0-9])",
        RegexOption.IGNORE_CASE
    )
    private val amtVerbPrefix = Regex(
        "(?:debited|credited|paid|spent|sent|withdrawn|refund(?:ed)?|received|" +
        "transfer(?:red)?|deposited|purchase(?:d)?|charged|deducted|used)\\s+" +
        "(?:of|by|with|for|amounting\\s+to)?\\s*(?:Rs\\.?|INR\\.?|₹)?\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)",
        RegexOption.IGNORE_CASE
    )
    private val amtTrailingSlash = Regex(
        "([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*/\\-"
    )
    private val amtVerbSuffix = Regex(
        "(?<![A-Za-z0-9])([0-9][0-9,]*(?:\\.[0-9]{1,2})?)\\s*(?:debited|credited|paid|spent|withdrawn|transferred|charged|deducted|used|done)",
        RegexOption.IGNORE_CASE
    )

    private val refLabelPatterns = listOf(
        Regex("\\bUPI\\s*Ref(?:\\s*[Nn]o\\.?)?[:\\-\\s]+([A-Za-z0-9]{8,20})\\b", RegexOption.IGNORE_CASE),
        Regex("Ref\\s*[Nn]o\\.?/(?:[A-Za-z0-9]*/)?([A-Za-z0-9]{8,25})(?:/|\\s|$)", RegexOption.IGNORE_CASE),
        Regex("/[A-Za-z]*UTR/([A-Za-z0-9]{8,25})(?:/|\\s|$)", RegexOption.IGNORE_CASE),
        Regex("\\bRef\\s*[Nn]o\\.?[:\\-\\s]+([A-Za-z0-9]{8,20})\\b", RegexOption.IGNORE_CASE),
        Regex("\\bUTR\\s*(?:[Nn]o\\.?)?[:\\-\\s]+([A-Za-z0-9]{8,25})\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(?:Trans(?:action)?\\s*ID|Txn\\s*ID)[:\\-\\s]+([A-Za-z0-9]{6,20})\\b", RegexOption.IGNORE_CASE),
        Regex("\\bIMPS\\s*Ref\\s*(?:[Nn]o\\.?)?[:\\-\\s]+([A-Za-z0-9]{8,20})\\b", RegexOption.IGNORE_CASE),
        Regex("\\bRRN[:\\-\\s]+([0-9]{8,15})\\b", RegexOption.IGNORE_CASE),
        Regex("\\bOrder\\s*ID[:\\-\\s]+([A-Za-z0-9]{6,20})\\b", RegexOption.IGNORE_CASE)
    )

    private val refEmbeddedUpi = listOf(
        Regex("UPI/(?:P2[PM]/)?([0-9]{10,15})(?:/|\\s|$)", RegexOption.IGNORE_CASE),
        Regex("(?<!/)/([0-9]{10,15})/(?!/)")
    )

    private val creditCardRegex = Regex(
        "\\b(?:" +
            "credit\\s*card|" +
            "cc\\s*(?:no|ending|xxxx|\\*)|" +
            "card\\s+ending\\s+in|" +
            "credit\\s+card\\s+no|" +
            "onecard|rupay\\s+card|amex\\s+card|diners\\s+card|slice\\s+card|" +
            "(?:avl|avail(?:able)?|total)\\.?\\s*(?:credit\\s*)?l(?:i)?m(?:i)?t" +
        ")\\b",
        RegexOption.IGNORE_CASE
    )
    private val nonExecutedTxnRegex = Regex(
        "\\b(?:" +
            "(?:is|has\\s+been|was|been)\\s+cancell?ed\\b|" +
            "cancell?ed\\s+(?:on|due|at|for|your)|" +
            "declined\\b|unsuccessful\\b|" +
            "(?:txn|trxn|transaction|payment|order|si|mandate|request)\\s+(?:is\\s+|has\\s+been\\s+|was\\s+)?(?:declined|failed|rejected|cancell?ed|paused|suspended|revoked)|" +
            "could\\s+not\\s+be\\s+processed|not\\s+processed|" +
            "(?:sihub|si|standing\\s+instruction|mandate|autopay)\\b.{0,120}\\b(?:cancell?ed|paused|suspended|revoked|registered|created|modified|scheduled|upcoming)\\b" +
        ")",
        RegexOption.IGNORE_CASE
    )
    private val explicitRefundCreditRegex = Regex(
        "\\b(?:refund(?:ed)?|reversal|reversed|credited\\s+back|cashback)\\b",
        RegexOption.IGNORE_CASE
    )

    private val feePromoRegex = Regex(
        "\\b(?:annual|joining|renewal|membership|subscription)\\s+(?:fee|charge|membership|renewed)\\b.{0,40}\\b(?:waived|free|zero|nil|reversal|reversed|0\\b)",
        RegexOption.IGNORE_CASE
    )

    fun isRejectedNonTransaction(body: String?): Boolean {
        if (body.isNullOrBlank()) return false
        if (mandateIgnoreRegex.containsMatchIn(body) || promotionalIgnoreRegex.containsMatchIn(body) || otpRegex.containsMatchIn(body)) {
            return true
        }
        if (feePromoRegex.containsMatchIn(body)) return true
        val masked = body
            .replace(Regex("credit\\s*card", RegexOption.IGNORE_CASE), "card_instrument")
            .replace(Regex("debit\\s*card", RegexOption.IGNORE_CASE), "card_instrument")
        if (promoFooterIfNoDebitRegex.containsMatchIn(body) && !strongDebitRegex.containsMatchIn(masked)) {
            return true
        }
        return nonExecutedTxnRegex.containsMatchIn(body) && !explicitRefundCreditRegex.containsMatchIn(body)
    }

    fun isCreditCardSms(body: String?): Boolean {
        if (body.isNullOrBlank()) return false
        val bankDebitTowardsCard = Regex(
            "\\b(?:from|a/c|acct|account)\\b.*?\\btowards\\b.*?credit\\s*card",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(body)
        if (bankDebitTowardsCard &&
            !Regex("\\b(?:avl|available)\\s*(?:credit\\s*)?l(?:i)?m(?:i)?t\\b", RegexOption.IGNORE_CASE).containsMatchIn(body)
        ) return false
        return creditCardRegex.containsMatchIn(body)
    }

    fun parse(sender: String?, body: String, receivedAt: Long): Transaction? {
        if (body.isBlank()) return null

        if (isRejectedNonTransaction(body)) return null

        val senderLower = (sender ?: "").lowercase()
        if (bnplSenders.any { senderLower.contains(it) }) return null
        if (promoSenders.any { senderLower.contains(it) }) return null

        val maskedBody = body
            .replace(Regex("credit\\s*card", RegexOption.IGNORE_CASE), "card_instrument")
            .replace(Regex("debit\\s*card", RegexOption.IGNORE_CASE), "card_instrument")

        val hasCredit = strongCreditRegex.containsMatchIn(maskedBody)
        val isCreditCard = isCreditCardSms(body)
        // Actual debit/spend verb (plus optional Rs/INR prefix + done/made/charged/used on card), never bare no-verb card notices.
        val hasDebit  = strongDebitRegex.containsMatchIn(maskedBody) ||
            sentAmountRegex.containsMatchIn(maskedBody) ||
            amtVerbSuffix.containsMatchIn(maskedBody)
        if (!hasCredit && !hasDebit) return null

        val balanceMatch = balanceSectionRegex.find(body)
        val txnText = if (balanceMatch != null && balanceMatch.range.first > 10)
            body.substring(0, balanceMatch.range.first) else body

        val amountStr = extractAmount(txnText) ?: extractAmount(body) ?: return null
        val paise = amountStr.replace(",", "").trimEnd('/', '-')
            .toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: return null
        if (paise <= 0L) return null

        val type = resolveType(body, maskedBody, hasCredit, hasDebit) ?: return null

        val normalizedBody   = body.trim().replace("\\s+".toRegex(), " ")
        val normalizedSender = normalizeSender(sender)
        val refId            = extractRefId(normalizedBody)
        val merchant         = extractMerchant(body, type)
        val accountSuffix    = extractAccountSuffix(body)
        val storedSuffix     = AccountsAnalyzer.last4(body) ?: accountSuffix
        val occurredAt       = extractOccurredAt(txnText, receivedAt)

        val tsMin = (receivedAt / 60_000L) * 60_000L
        val tsDay = (receivedAt / 86_400_000L) * 86_400_000L
        val fingerprint = when {
            !refId.isNullOrBlank() ->
                sha256("ref|$normalizedSender|$refId|$paise")
            isCreditCard ->
                sha256("cc|$normalizedSender|$paise|$tsMin")
            !accountSuffix.isNullOrBlank() ->
                sha256("acct|$normalizedSender|$accountSuffix|$paise|$type|$tsDay")
            else ->
                sha256("body|$normalizedSender|$normalizedBody|$tsMin|$paise")
        }

        return Transaction(
            amountPaise   = paise,
            type          = type,
            category      = Categorizer.classify(merchant, body, type),
            merchant      = merchant,
            occurredAt    = occurredAt,
            sender        = sender,
            fingerprint   = fingerprint,
            isCreditCard  = isCreditCard,
            refId         = refId,
            rawBody       = body,
            accountSuffix = storedSuffix
        )
    }

    private fun extractRefId(body: String): String? {
        for (p in refLabelPatterns) {
            p.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.length >= 6 }?.let { return it }
        }
        for (p in refEmbeddedUpi) {
            p.find(body)?.groupValues?.getOrNull(1)?.takeIf { it.length >= 10 }?.let { return it }
        }
        return null
    }

    fun extractAccountSuffix(body: String): String? =
        Regex("(?:A/c|Account|Acct)\\s+[X*05-9]{0,10}([0-9]{4})\\b", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)

    private fun extractAmount(text: String): String? {
        amtCurrencyPrefixPaise.find(text)?.let { return "0.${it.groupValues[1]}" }
        amtCurrencyPrefix.find(text)?.let { return it.groupValues[1] }
        amtVerbPrefix.find(text)?.let { return it.groupValues[1] }
        amtTrailingSlash.find(text)?.let { return it.groupValues[1] }
        amtVerbSuffix.find(text)?.let { return it.groupValues[1] }
        return null
    }

    private fun resolveType(original: String, masked: String, hasCredit: Boolean, hasDebit: Boolean): TransactionType? {
        if (Regex("payment\\s+(?:of\\s+.*)?received\\s+towards|payment\\s+received\\s+for", RegexOption.IGNORE_CASE).containsMatchIn(original)) return TransactionType.CREDIT
        if (Regex("\\b(?:refund|cashback|reversal|salary\\s+credited)\\b", RegexOption.IGNORE_CASE).containsMatchIn(masked)) return TransactionType.CREDIT
        return when {
            hasCredit && !hasDebit -> TransactionType.CREDIT
            hasDebit && !hasCredit -> TransactionType.DEBIT
            hasCredit && hasDebit  -> {
                val cp = strongCreditRegex.find(masked)?.range?.first ?: Int.MAX_VALUE
                val dp = strongDebitRegex.find(masked)?.range?.first ?: Int.MAX_VALUE
                if (cp < dp) TransactionType.CREDIT else TransactionType.DEBIT
            }
            else -> null
        }
    }

    private val bodyDateTimeRegex = Regex(
        "\\b(?:on|dated)\\s+(\\d{1,2}[-/](?:\\d{1,2}|[A-Za-z]{3,9})[-/]\\d{2,4}|\\d{1,2}\\s+[A-Za-z]{3,9}\\s+\\d{2,4}|\\d{1,2}[A-Za-z]{3}\\d{2,4}|\\d{4}-\\d{2}-\\d{2})(?:[:\\s]+(?:at\\s+)?(\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AP]M)?))?",
        RegexOption.IGNORE_CASE
    )
    private val smsDateFormats: List<DateTimeFormatter> = listOf(
        "d-M-yyyy", "d/M/yyyy", "d-M-yy", "d/M/yy",
        "d-MMM-yyyy", "d-MMM-yy", "d/MMM/yyyy", "d/MMM/yy",
        "d MMM yyyy", "d MMM yy", "d MMMM yyyy", "d MMMM yy",
        "dMMMyyyy", "dMMMyy", "yyyy-MM-dd", "d-MMMM-yyyy"
    ).map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
    }
    private val smsTimeFormats: List<DateTimeFormatter> = listOf(
        "H:mm:ss", "H:mm", "h:mm:ss a", "h:mm a", "h:mma"
    ).map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
    }

    internal fun extractOccurredAt(body: String, receivedAt: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        if (receivedAt < 946_684_800_000L) return receivedAt
        val match = bodyDateTimeRegex.find(body) ?: return receivedAt
        val rawDate = match.groupValues[1].trim().replace(Regex("(?i)\\bsept\\b"), "Sep")
        val parsedDate = smsDateFormats.firstNotNullOfOrNull { f ->
            runCatching { LocalDate.parse(rawDate, f) }.getOrNull()?.let { if (it.year < 100) it.plusYears(2000) else it }
        } ?: return receivedAt
        val receivedZdt = Instant.ofEpochMilli(receivedAt).atZone(zone)
        val receivedDate = receivedZdt.toLocalDate()
        if (parsedDate.isBefore(receivedDate.minusDays(60)) || parsedDate.isAfter(receivedDate.plusDays(1))) {
            return receivedAt
        }
        val rawTime = match.groupValues.getOrNull(2)?.trim()?.replace(Regex("\\s+"), " ").orEmpty()
        val parsedTime = if (rawTime.isNotEmpty()) {
            smsTimeFormats.firstNotNullOfOrNull { f -> runCatching { LocalTime.parse(rawTime, f) }.getOrNull() }
        } else null
        return when {
            parsedTime != null -> parsedDate.atTime(parsedTime).atZone(zone).toInstant().toEpochMilli()
            parsedDate == receivedDate -> receivedAt
            else -> parsedDate.atTime(receivedZdt.toLocalTime()).atZone(zone).toInstant().toEpochMilli()
        }
    }

    private fun extractMerchant(body: String, type: TransactionType): String? =
        findMerchant(body, type)?.let { m ->
            if (m == Categorizer.QR_MERCHANT) m
            // Known brand wins ("Myntra Designs" -> "Myntra"); otherwise drop gateway words ("Abcstore Rzp" -> "Abcstore")
            else Categorizer.brandOf(m) ?: stripGateways(m)
        }

    private val posStarPrefixRegex = Regex("^(?:pyu|payu|rzp|vps|vin|pos|ecom|bil|pp|pnb|cf|jus|ind)\\*(.+)$", RegexOption.IGNORE_CASE)

    private fun stripGateways(name: String): String {
        val unwrapped = posStarPrefixRegex.find(name.trim())?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.length >= 2 } ?: name
        val kept = unwrapped.split(" ").filter { it.isNotBlank() && it.lowercase() !in Categorizer.gatewayWords }
        return if (kept.isEmpty()) unwrapped else kept.joinToString(" ")
    }

    private fun findMerchant(body: String, type: TransactionType): String? {
        var qr = false
        for (m in Regex("(?:to|from|by|towards|at)?\\s*(?:VPA\\s+)?([A-Za-z0-9._\\-]+@[A-Za-z0-9]+)", RegexOption.IGNORE_CASE).findAll(body)) {
            val handle = m.groupValues[1].substringBefore("@").trim()
            // Shop QR codes (paytmqr…, Q123…@ybl, bharatpe…) carry no shop name
            if (Categorizer.isQrHandle(handle)) { qr = true; continue }
            if (handle.isNotEmpty() && !handle.matches(Regex("^\\d+$"))) {
                val c = cleanMerchant(handle.replace(".", " ").replace("_", " ").replace("-", " "))
                if (isValidMerchant(c)) return formatTitle(c)
            }
        }
        for (p in listOf(
            Regex("UPI/(?:P2[PM]/)?[0-9]+/([A-Za-z0-9 .&@_\\-]+?)(?:/|\\s+|$)", RegexOption.IGNORE_CASE),
            Regex("Info:\\s*UPI/[0-9]*/([A-Za-z0-9 .&@_\\-]+?)(?:/|\\s+|$)", RegexOption.IGNORE_CASE),
            Regex("Info:\\s*(?:VPS|VIN|POS|ECOM|BIL|MER|INB)[*:/\\-\\s]+([A-Za-z][A-Za-z0-9 .&_\\-*]{1,34}?)(?=\\.|,|;|$|\\s+(?:on|avl|avail|bal|ref))", RegexOption.IGNORE_CASE),
            Regex("Info:\\s*([A-Za-z][A-Za-z0-9 .&_\\-]{2,28})/[0-9]{6,}", RegexOption.IGNORE_CASE),
            Regex("Info:\\s*(?!UPI\\b|NEFT\\b|IMPS\\b|RTGS\\b)([A-Za-z][A-Za-z0-9 .&_\\-*]{2,32}?)(?=\\.|,|;|$|\\s+(?:on|avl|avail|bal|ref))", RegexOption.IGNORE_CASE)
        )) {
            for (m in p.findAll(body)) {
                val c = cleanMerchant(m.groupValues[1])
                if (isValidMerchant(c)) return formatTitle(c)
            }
        }
        for (p in listOfNotNull(
            Regex("(?:spent\\s+at|purchase(?:d)?\\s+at|swiped\\s+at|used\\s+at)\\s+([A-Za-z0-9 .&_\\-]{2,40}?)(?=\\s+(?:on|via|using|ref|upi|avl|avail|bal|dated|for)|[,.;]|$)", RegexOption.IGNORE_CASE),
            Regex("(?:paid\\s+to|sent\\s+to|transfer(?:red)?\\s+to)\\s+([A-Za-z0-9 .&_\\-]{2,40}?)(?=\\s+(?:on|via|using|ref|upi|avl|avail|bal|dated)|[,.;]|$)", RegexOption.IGNORE_CASE),
            Regex("(?:towards)\\s+([A-Za-z0-9 .&_\\-]{2,40}?)(?=\\s+(?:on|via|using|ref|upi|avl|avail|bal|dated|is|not\\s+you|not\\s+done|if\\s+not)|[,.;(\\r\\n]|$)", RegexOption.IGNORE_CASE),
            Regex("(?:refund\\s+from|cashback\\s+from|received\\s+from)\\s+([A-Za-z0-9 .&_\\-]{2,40}?)(?=\\s+(?:on|via|using|ref|upi|credited|order)|[,.;]|$)", RegexOption.IGNORE_CASE),
            // Card SMS: "... on HDFC Bank Card x1234 at AMAZON PAY INDIA on 12-12-26"
            Regex("\\bMerchant(?:\\s+Name)?\\s*[:\\-]\\s*([A-Za-z0-9][A-Za-z0-9 .&_*'\\-]{1,40}?)(?=\\r?\\n|[.,;(]|\\s+(?:on|dated|ref|avl|avail|bal)|$)", RegexOption.IGNORE_CASE),
            Regex("\\bat\\s+([A-Za-z0-9][A-Za-z0-9 .&_*'\\-]{1,40}?)(?=\\s+(?:on|dated|via|using|ref|txn|trxn|for|not\\s+you|not\\s+done|if\\s+not)\\b|\\.(?:\\s|avl|avail|bal|$)|[,;(\\r\\n]|\\s+avl|\\s+avail|$)", RegexOption.IGNORE_CASE),
            Regex("\\bon\\s+\\d{1,2}[-/](?:\\d{1,2}|[A-Za-z]{3,9})[-/]\\d{2,4}(?:[:\\s]+\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AP]M)?)?\\s+on\\s+([A-Za-z][A-Za-z0-9 .&_*'\\-]{1,40}?)(?=\\s+(?:via|using|ref|txn|trxn|for|avl|avail|not\\s+you|not\\s+done|if\\s+not)\\b|\\.(?:\\s|avl|avail|bal|$)|[,;(\\r\\n]|$)", RegexOption.IGNORE_CASE),
            Regex("\\s+@\\s+([A-Za-z][A-Za-z0-9 .&_*'\\-]{1,36}?)(?=\\s+(?:on|dated|via|using|ref|txn|for|not\\s+you|not\\s+done|if\\s+not)\\b|\\.(?:\\s|avl|avail|bal|$)|[,;(\\r\\n]|\\s+avl|\\s+avail|$)", RegexOption.IGNORE_CASE),
            Regex("\\bto\\s+([A-Za-z][A-Za-z0-9 .&_\\-]{1,38}?)(?=\\s+(?:on|via|using|ref|upi|avl|avail|bal|dated)|[,.;(\\r\\n]|$)", RegexOption.IGNORE_CASE),
            if (type == TransactionType.CREDIT)
                Regex("\\bfrom\\s+([A-Za-z][A-Za-z0-9 .&_\\-]{1,38}?)(?=\\s+(?:on|via|using|ref|upi|credited|order|avl|avail|bal|dated)|[,.;(\\r\\n]|$)", RegexOption.IGNORE_CASE)
            else null,
            Regex("\\bfor\\s+([A-Za-z][A-Za-z0-9 .&_'\\-]{1,35}?)(?=\\s+(?:subscription|membership|plan|order|recharge|on|via|using|ref|upi|avl|avail|bal|dated|not\\s+you|not\\s+done|if\\s+not)|[,.;(\\r\\n]|$)", RegexOption.IGNORE_CASE)
        )) {
            for (m in p.findAll(body)) {
                val c = cleanMerchant(m.groupValues.getOrNull(1) ?: continue)
                if (isValidMerchant(c) && !Categorizer.isQrHandle(c.replace(" ", "")) &&
                    !c.matches(Regex("(?i)^(?:a/c|ac|acct|account|card|your|using|any|more|not|this|that|txn|trxn|transaction|purchase|order|amt|amount|help|support|query|enquir\\w*|disput\\w*|block\\w*|xx?\\d+|\\*+\\d+|(?:a|an)\\s+(?:txn|trxn|transaction|purchase|order|amt|amount))(?:\\s|$).*"))) return formatTitle(c)
            }
        }
        // Multi-line Axis / bank card SMS: standalone merchant line between date and Avl Limit
        if (body.contains('\n')) {
            val ignoreLine = Regex(
                "(?i)\\b(?:spent|debited|credited|rs\\.?|inr|₹|card|bank|a/c|acct|account|avl|avail|bal|limit|not\\s+you|sms\\s+block|call|http|helpline|ending|ref\\s*no|upi\\s*ref|trxn)\\b|^\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4}"
            )
            for (rawLine in body.lines()) {
                val trimmed = rawLine.trim()
                if (trimmed.length in 2..40 && trimmed.count(Char::isLetter) >= 2 && !ignoreLine.containsMatchIn(trimmed)) {
                    val c = cleanMerchant(trimmed)
                    if (isValidMerchant(c) && !Categorizer.isQrHandle(c.replace(" ", ""))) return formatTitle(c)
                }
            }
        }
        return if (qr) Categorizer.QR_MERCHANT else null
    }

    private fun cleanMerchant(raw: String): String {
        var s = raw.trim().trimEnd('.', ',', '-', '/')
        s = s.replace(Regex("\\b(?:Rs\\.?|INR)\\b.*", RegexOption.IGNORE_CASE), "").trim()
        s = s.replace(Regex("^(?:VPA|Info|NEFT|IMPS|UPI|P2P|P2M)\\s*", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex("\\s+(?:PVT\\.?\\s*LTD|PRIVATE\\s*LIMITED|LTD|LIMITED|INDIA|SERVICES|PAYMENTS|LLP|INC)\\b", RegexOption.IGNORE_CASE), "")
        return s.trim().trimEnd('.', ',', '-', '/')
    }

    private fun isValidMerchant(c: String): Boolean {
        if (c.length < 2) return false
        val bad = setOf("account","a/c","acct","card","credit card","debit card","your","available","balance","bank","otp","inr","rs","payment","transfer","not you","call","sms","with","to","for","from","on","the","at","is","by","credited","debited","instrument","card_instrument","info")
        if (bad.any { c.equals(it, ignoreCase = true) }) return false
        if (c.matches(Regex("^[0-9]+$"))) return false
        if (c.matches(Regex("^\\d{1,2}[-/]\\w+[-/]\\d{2,4}$"))) return false
        if (c.matches(Regex("^(?:Rs\\.?|INR)?\\s*[0-9,.]+$", RegexOption.IGNORE_CASE))) return false
        return true
    }

    private val commonShortWords = setOf("THE", "BIG", "AND", "FOR", "NEW", "OLD", "ALL", "ONE", "TWO", "HOT", "BOX", "DAY", "PET", "FEE", "TAX", "GYM", "SPA", "TEA", "BAR", "PUB", "CAB", "BUS", "CAR", "RED", "TOP")

    private fun formatTitle(name: String) = name.split(" ").filter { it.isNotBlank() }.joinToString(" ") { w ->
        if (w.all { it.isUpperCase() } && w.length <= 3 && w !in commonShortWords) w
        else w.lowercase(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    private fun normalizeSender(sender: String?): String? {
        if (sender == null) return null
        val parts = sender.split("-", limit = 2)
        return if (parts.size > 1 && parts[0].length <= 3) parts[1].uppercase() else sender.uppercase()
    }

    private fun sha256(input: String) = MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
}
