package com.smartspend.ai.sms

import com.smartspend.ai.data.CardBill
import com.smartspend.ai.domain.AccountsAnalyzer
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/**
 * Reads credit card statement SMS ("Total amt due Rs 12,345, min due Rs 620, due by 05-Jan-27")
 * into a [CardBill]. These messages are ignored by [FinancialSmsParser] because they are not
 * transactions, so this runs separately.
 */
object CardBillParser {

    private val statementHint = Regex(
        "(?:statement|stmt|bill)\\b.*(?:due|payable)|(?:total\\s+(?:amt|amount)\\s+due|amount\\s+due|amt\\s+due|total\\s+due)",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val cardHint = Regex("credit\\s*card|\\bcard\\b|\\bcc\\b", RegexOption.IGNORE_CASE)

    private val amount = "(?:rs\\.?|inr|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)"
    private val totalDue = Regex(
        "(?:total\\s+(?:amt|amount)\\s+due|total\\s+due|amount\\s+due|amt\\s+due|total\\s+outstanding|amount\\s+payable)\\s*(?:is|of|:|-)?\\s*$amount",
        RegexOption.IGNORE_CASE
    )
    private val minDue = Regex(
        "(?:min(?:imum)?\\.?\\s+(?:amt\\.?\\s+|amount\\s+)?due)\\s*(?:is|of|:|-)?\\s*$amount",
        RegexOption.IGNORE_CASE
    )
    private val dueDate = Regex(
        "(?:due\\s+(?:date|on|by)|pay\\s+by|payable\\s+by|before)\\s*(?:is|:|-)?\\s*" +
            "([0-9]{1,2}[-/ .](?:[0-9]{1,2}|[A-Za-z]{3,9})[-/ .,]*[0-9]{2,4})",
        RegexOption.IGNORE_CASE
    )

    private val dateFormats: List<DateTimeFormatter> = listOf(
        "d-M-yyyy", "d/M/yyyy", "d.M.yyyy", "d-M-yy", "d/M/yy", "d.M.yy",
        "d-MMM-yyyy", "d-MMM-yy", "d MMM yyyy", "d MMM yy", "d/MMM/yyyy", "d MMMM yyyy", "d-MMMM-yyyy"
    ).map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
    }

    fun parse(sender: String?, body: String, receivedAt: Long, zone: ZoneId = ZoneId.systemDefault()): CardBill? {
        if (!statementHint.containsMatchIn(body) || !cardHint.containsMatchIn(body)) return null
        val total = totalDue.find(body)?.groupValues?.get(1)?.toPaise() ?: return null
        if (total <= 0) return null
        val due = dueDate.find(body)?.groupValues?.get(1)?.let { parseDate(it) } ?: return null
        val dueMillis = due.atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        // Ignore statements whose due date is long before the SMS arrived (bad parse)
        if (dueMillis < receivedAt - 5L * 86_400_000L) return null

        val bank = AccountsAnalyzer.bankFromSender(sender)
        val last4 = AccountsAnalyzer.last4(body)
        val label = "$bank Card" + (last4?.let { " ••$it" } ?: "")
        return CardBill(
            cardLabel = label,
            amountDuePaise = total,
            minDuePaise = minDue.find(body)?.groupValues?.get(1)?.toPaise(),
            dueDate = dueMillis,
            receivedAt = receivedAt,
            fingerprint = sha256("bill|$label|$total|$due")
        )
    }

    internal fun parseDate(raw: String): LocalDate? {
        val cleaned = raw.trim().trimEnd('.', ',').replace(Regex("\\s+"), " ").replace(", ", " ")
        for (f in dateFormats) {
            try {
                var d = LocalDate.parse(cleaned, f)
                if (d.year < 100) d = d.plusYears(2000)
                return d
            } catch (_: Exception) { }
        }
        return null
    }

    private fun String.toPaise(): Long? = replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong()

    private fun sha256(input: String) = MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray()).joinToString("") { "%02x".format(it) }
}
