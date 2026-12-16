package com.smartspend.ai.domain

import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionSource
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import kotlin.math.abs

/** Works out how a transaction was paid, from the SMS text. */
object PaymentModes {
    private val atm = Regex("\\b(?:atm|cash\\s*w(?:ith)?d(?:rawa)?l|cash\\s+withdrawn|nfs\\b|atm\\s*wdl)", RegexOption.IGNORE_CASE)
    private val upi = Regex("\\bupi\\b|\\bvpa\\b|@ok[a-z]+|@ybl|@paytm|@apl|@ibl|@axl|gpay|phonepe|bhim", RegexOption.IGNORE_CASE)
    private val card = Regex("\\b(?:credit|debit)\\s*card\\b|\\bcard\\s+(?:no\\.?\\s*)?(?:ending|xx|\\*)|\\bpos\\b|\\bcard\\s+x", RegexOption.IGNORE_CASE)
    private val netbanking = Regex("\\b(?:neft|imps|rtgs|net\\s*banking|netbanking|internet\\s+banking|\\bib\\b)", RegexOption.IGNORE_CASE)

    fun infer(t: Transaction): PaymentMode? {
        if (t.source == TransactionSource.MANUAL) return t.paymentMode
        val body = t.rawBody ?: return if (t.isCreditCard) PaymentMode.CARD else null
        return when {
            atm.containsMatchIn(body) -> PaymentMode.ATM
            upi.containsMatchIn(body) -> PaymentMode.UPI
            t.isCreditCard || card.containsMatchIn(body) -> PaymentMode.CARD
            netbanking.containsMatchIn(body) -> PaymentMode.NETBANKING
            else -> PaymentMode.OTHER
        }
    }
}

/**
 * Finds transactions that only move your own money around, so they don't count as
 * spending or income:
 *  - ATM withdrawals (the cash goes to your cash wallet)
 *  - Credit card bill payments (the card spends were already counted)
 *  - A debit from one of your accounts matched by a credit of the same amount into another
 *    of your accounts within 2 days (or sharing the same UPI/UTR reference)
 */
object TransferDetector {
    private const val DAY = 86_400_000L

    private val explicitBillHint = Regex(
        "\\b(?:credit\\s*card\\s+(?:bill\\s+)?payment|cc\\s+(?:bill\\s+)?payment|card\\s+bill\\s+payment)\\b",
        RegexOption.IGNORE_CASE
    )
    private val cardBillPayment = Regex(
        "(?:payment|paid|pymt)\\s+(?:of\\s+)?(?:rs\\.?|inr|₹)?\\s*[0-9,.]*\\s*(?:has\\s+been\\s+)?(?:received|credited)\\s*" +
            "(?:towards|to|for|on)\\s+(?:your\\s+)?(?:\\w+\\s+){0,3}(?:bank\\s+)?credit\\s*card" +
            "|credit\\s*card\\s+(?:bill\\s+)?(?:payment|dues|bill)\\b|\\bcc\\s+(?:bill\\s+)?payment\\b|\\bcard\\s+bill\\s+payment\\b" +
            "|payment\\s+received\\s+(?:on|for|towards)\\s+(?:your\\s+)?(?:\\w+\\s+){0,3}card" +
            "|(?:towards\\s+(?:the\\s+)?(?:payment\\s+of\\s+)?(?:your\\s+)?(?:\\w+\\s+){0,3}(?:bank\\s+)?credit\\s*card)",
        RegexOption.IGNORE_CASE
    )
    private val bankToCardBill = Regex(
        "\\b(?:debited\\s+from|from)\\s+(?:your\\s+)?(?:\\w+\\s+){0,3}(?:a/c|acct|account)\\b.*?\\btowards\\b.*?credit\\s*card",
        RegexOption.IGNORE_CASE
    )
    private val credMerchant = Regex("^\\s*cred(?:\\s+club)?\\s*$", RegexOption.IGNORE_CASE)
    private val salaryOrRefund = Regex("salary|refund|cashback|reversal|interest|dividend", RegexOption.IGNORE_CASE)

    fun isAtmWithdrawal(t: Transaction): Boolean =
        t.type == TransactionType.DEBIT && t.source != TransactionSource.MANUAL &&
            (t.paymentMode == PaymentMode.ATM || PaymentModes.infer(t) == PaymentMode.ATM)

    fun isCardBillPayment(
        t: Transaction,
        includeCardSpendsInExpenses: Boolean = ExpensePolicy.includeCreditCard
    ): Boolean {
        val body = t.rawBody ?: return false
        if (t.type == TransactionType.CREDIT && t.isCreditCard &&
            Regex("\\bpayment\\b", RegexOption.IGNORE_CASE).containsMatchIn(body) && !salaryOrRefund.containsMatchIn(body)) return true
        // When card swipes are excluded from Expenses, bank debits paying the credit card bill ARE real bank expenses.
        if (!includeCardSpendsInExpenses && t.type == TransactionType.DEBIT && !t.isCreditCard) return false
        if (t.type == TransactionType.DEBIT && credMerchant.matches(t.merchant ?: "")) return true
        if (t.type == TransactionType.DEBIT && t.isCreditCard && !explicitBillHint.containsMatchIn(body) && !bankToCardBill.containsMatchIn(body)) {
            return false
        }
        return cardBillPayment.containsMatchIn(body) || bankToCardBill.containsMatchIn(body)
    }

    /** Ids of transactions that should be treated as transfers (ignores what the user set by hand). */
    fun detect(
        txns: List<Transaction>,
        includeCardSpendsInExpenses: Boolean = ExpensePolicy.includeCreditCard
    ): Set<Long> {
        val result = mutableSetOf<Long>()
        val sms = txns.filter { it.source != TransactionSource.MANUAL } // SMS and imported statements
        sms.forEach { t -> if (isAtmWithdrawal(t) || isCardBillPayment(t, includeCardSpendsInExpenses)) result += t.id }

        // Same reference number on a debit and a credit → money moved between own accounts
        sms.filter { it.refId != null && (includeCardSpendsInExpenses || !it.isCreditCard) }
            .groupBy { it.refId }.values.forEach { group ->
                if (group.any { it.type == TransactionType.DEBIT } && group.any { it.type == TransactionType.CREDIT }) {
                    group.forEach { result += it.id }
                }
            }

        // Debit from account A matched by an equal credit into a different account B within 2 days
        val credits = sms.filter {
            it.type == TransactionType.CREDIT && it.id !in result &&
                (includeCardSpendsInExpenses || !it.isCreditCard) &&
                !salaryOrRefund.containsMatchIn(it.rawBody ?: "")
        }.sortedBy { it.occurredAt }.toMutableList()
        sms.filter {
            it.type == TransactionType.DEBIT && it.id !in result &&
                (includeCardSpendsInExpenses || !it.isCreditCard)
        }.sortedBy { it.occurredAt }.forEach { d ->
            val dAcc = accountKey(d) ?: return@forEach
            val match = credits.firstOrNull { c ->
                c.amountPaise == d.amountPaise && abs(c.occurredAt - d.occurredAt) <= 2 * DAY &&
                    accountKey(c)?.let { it != dAcc } == true
            }
            if (match != null) {
                result += d.id; result += match.id
                credits.remove(match)
            }
        }
        return result
    }

    /** Bank + last 4 digits, only when the last 4 digits are known. */
    private fun accountKey(t: Transaction): String? {
        val last4 = t.accountSuffix ?: AccountsAnalyzer.last4(t.rawBody ?: return null) ?: return null
        return AccountsAnalyzer.bankFromSender(t.sender) + "|" + last4 + "|" + t.isCreditCard
    }
}

/** Cash in hand: ATM withdrawals in, cash expenses out. */
object CashWallet {
    data class Summary(val withdrawnPaise: Long, val spentPaise: Long, val receivedPaise: Long) {
        val balancePaise: Long get() = withdrawnPaise + receivedPaise - spentPaise
    }

    fun summarize(txns: List<Transaction>): Summary = Summary(
        withdrawnPaise = txns.filter { TransferDetector.isAtmWithdrawal(it) && it.isTransfer }.sumOf { it.amountPaise },
        spentPaise = txns.filter { it.paymentMode == PaymentMode.CASH && it.isSpend }.sumOf { it.amountPaise },
        receivedPaise = txns.filter { it.paymentMode == PaymentMode.CASH && it.isIncome }.sumOf { it.amountPaise }
    )
}
