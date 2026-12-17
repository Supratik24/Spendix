package com.smartspend.ai.statement

import com.smartspend.ai.i18n.tr

import com.smartspend.ai.data.TransactionType
import java.time.LocalDate
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale

/** One transaction line from a bank statement. */
data class StatementRow(
    val date: LocalDate,
    val description: String,
    val amountPaise: Long,
    val type: TransactionType,
    val balancePaise: Long? = null,
    val ref: String? = null
)

data class ParsedStatement(
    val rows: List<StatementRow>,
    val bank: String?,
    val accountLast4: String?,
    val warnings: List<String> = emptyList(),
    val isCreditCard: Boolean = false
)

/**
 * Reads bank statements exported as CSV (or text pulled out of a PDF). Works without knowing
 * the bank: it finds the header row, works out which columns hold the date, description,
 * withdrawal/deposit (or amount + Dr/Cr) and balance, and parses Indian date formats.
 */
object StatementParser {

    // ─── Dates & amounts ────────────────────────────────────────────────────

    private val datePatterns = listOf(
        "d/M/yyyy", "d/M/yy", "d-M-yyyy", "d-M-yy", "d.M.yyyy", "d.M.yy",
        "d-MMM-yyyy", "d-MMM-yy", "d MMM yyyy", "d MMM yy", "d/MMM/yyyy", "d/MMM/yy",
        "yyyy-MM-dd", "d MMMM yyyy", "MMM d, yyyy"
    ).map {
        DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(it).toFormatter(Locale.ENGLISH)
    }

    private val dateToken = Regex(
        "\\b(\\d{1,2}[/.-]\\d{1,2}[/.-]\\d{2,4}|\\d{1,2}[ /-](?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*[ /-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2})\\b",
        RegexOption.IGNORE_CASE
    )

    fun parseDate(raw: String): LocalDate? {
        val clean = raw.trim().replace(Regex("\\s+"), " ").replace(Regex("(?i)\\bsept\\b"), "Sep")
        val candidates = listOfNotNull(clean, clean.substringBefore(' '), dateToken.find(clean)?.value).distinct()
        for (c in candidates) for (f in datePatterns) {
            val d = runCatching { LocalDate.parse(c, f) }.getOrNull() ?: continue
            val fixed = if (d.year < 100) d.plusYears(2000) else d // "25" → 2025
            if (fixed.year in 2000..2100) return fixed
        }
        return null
    }

    private val amountToken = Regex("(?<![\\w.])-?(?:\\d{1,3}(?:,\\d{2,3})+|\\d+)\\.\\d{2}(?:\\s*(?:cr|dr)\\b)?", RegexOption.IGNORE_CASE)

    /** "1,23,456.78", "-500.00", "250.00 Cr" → paise (sign kept for minus; Cr/Dr handled by caller). */
    fun parseAmount(raw: String?): Long? {
        val s = raw?.trim()?.replace(Regex("(?i)\\s*(cr|dr|inr|rs\\.?|₹)"), "")?.replace(",", "")?.trim() ?: return null
        if (s.isEmpty() || s == "-") return null
        return s.toBigDecimalOrNull()?.movePointRight(2)?.toLong()
    }

    // ─── CSV ────────────────────────────────────────────────────────────────

    fun splitCsvLine(line: String, delimiter: Char): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == delimiter && !quoted -> { out += cur.toString().trim(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString().trim()
        return out
    }

    private data class Columns(
        val date: Int, val desc: Int, val debit: Int?, val credit: Int?, val amount: Int?, val drcr: Int?, val balance: Int?, val ref: Int?
    )

    private fun findColumns(header: List<String>): Columns? {
        val h = header.map { it.lowercase().replace(Regex("[^a-z/ ]"), " ").replace(Regex("\\s+"), " ").trim() }
        fun idx(vararg keys: String, exclude: Set<Int> = emptySet()) =
            h.indices.firstOrNull { i -> i !in exclude && keys.any { k -> h[i] == k || h[i].startsWith("$k ") || h[i].endsWith(" $k") || h[i].contains(k) } }
        val date = h.indices.firstOrNull { h[it].contains("date") && !h[it].contains("value") }
            ?: h.indices.firstOrNull { h[it].contains("date") } ?: return null
        val desc = idx("narration", "description", "particulars", "remarks", "details", "transaction details") ?: return null
        val debit = idx("withdrawal", "debit", "dr amount", "paid out", "money out")
        val credit = idx("deposit", "credit", "cr amount", "paid in", "money in")
        val balance = idx("balance", "closing")
        val drcr = h.indices.firstOrNull { h[it] in setOf("dr/cr", "cr/dr", "type", "dr / cr", "cr / dr", "debit/credit", "txn type") }
        val amount = if (debit == null || credit == null) idx("amount", exclude = setOfNotNull(balance)) else null
        val ref = idx("chq", "ref", "cheque")
        if ((debit == null || credit == null) && amount == null) return null
        return Columns(date, desc, debit, credit, amount, drcr, balance, ref)
    }

    fun parseCsv(text: String): ParsedStatement {
        val lines = text.replace("﻿", "").lines().filter { it.isNotBlank() }
        val delimiter = listOf(',', ';', '\t', '|').maxBy { d -> lines.take(40).sumOf { l -> l.count { it == d } } }
        var cols: Columns? = null
        var headerAt = -1
        for ((i, line) in lines.withIndex().take(60)) {
            cols = findColumns(splitCsvLine(line, delimiter))
            if (cols != null) { headerAt = i; break }
        }
        val meta = lines.take(maxOf(headerAt, 0) + 1).joinToString("\n")
        if (cols == null) {
            return ParsedStatement(emptyList(), detectBank(text), detectLast4(meta),
                listOf(tr("Couldn't find the column headings (Date, Narration, Withdrawal/Deposit…). Is this a bank statement CSV?")),
                isCreditCard = detectIsCreditCard(text))
        }
        val c = cols
        val rows = mutableListOf<StatementRow>()
        var prevBalance: Long? = null
        for (line in lines.drop(headerAt + 1)) {
            val cells = splitCsvLine(line, delimiter)
            val date = cells.getOrNull(c.date)?.let(::parseDate) ?: continue
            val desc = cells.getOrNull(c.desc)?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
            val balance = c.balance?.let { parseAmount(cells.getOrNull(it)) }
            var type: TransactionType? = null
            var amount: Long? = null
            if (c.debit != null && c.credit != null) {
                val d = parseAmount(cells.getOrNull(c.debit))?.let { kotlin.math.abs(it) }?.takeIf { it > 0 }
                val cr = parseAmount(cells.getOrNull(c.credit))?.let { kotlin.math.abs(it) }?.takeIf { it > 0 }
                if (d != null) { amount = d; type = TransactionType.DEBIT } else if (cr != null) { amount = cr; type = TransactionType.CREDIT }
            } else if (c.amount != null) {
                val cell = cells.getOrNull(c.amount).orEmpty()
                val v = parseAmount(cell)
                if (v != null && v != 0L) {
                    amount = kotlin.math.abs(v)
                    val marker = (c.drcr?.let { cells.getOrNull(it) } ?: cell).lowercase()
                    type = when {
                        marker.contains("dr") || marker.contains("debit") || marker.startsWith("d") && marker.length <= 2 -> TransactionType.DEBIT
                        marker.contains("cr") || marker.contains("credit") || marker.startsWith("c") && marker.length <= 2 -> TransactionType.CREDIT
                        v < 0 -> TransactionType.DEBIT
                        balance != null && prevBalance != null -> if (balance < prevBalance) TransactionType.DEBIT else TransactionType.CREDIT
                        else -> TransactionType.DEBIT
                    }
                }
            }
            if (amount == null || type == null) continue
            rows += StatementRow(date, desc, amount, type, balance, c.ref?.let { cells.getOrNull(it) }?.takeIf { it.isNotBlank() && it != "0" })
            if (balance != null) prevBalance = balance
        }
        val warnings = if (rows.isEmpty()) listOf(tr("Found the headings but no transactions under them.")) else emptyList()
        return ParsedStatement(rows, detectBank(text), detectLast4(meta), warnings, detectIsCreditCard(text))
    }

    // ─── PDF text ───────────────────────────────────────────────────────────

    private val openingBalance = Regex("opening\\s+balance[^0-9]{0,30}((?:\\d{1,3}(?:,\\d{2,3})+|\\d+)\\.\\d{2})", RegexOption.IGNORE_CASE)
    private val skipLine = Regex("^(?:opening|closing)\\s+balance|^page\\s+\\d|statement\\s+(?:of|for|summary)|^date\\b.*\\b(?:narration|description|particulars)", RegexOption.IGNORE_CASE)

    /**
     * PDF statements are tables flattened to text, so each transaction is a line that starts with
     * a date and ends with "amount balance". Debit or credit is worked out from how the balance
     * moves, which works the same for every bank. Wrapped descriptions are joined back.
     */
    fun parsePdfText(text: String): ParsedStatement {
        val lines = text.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
        var prevBalance: Long? = openingBalance.find(text)?.groupValues?.get(1)?.let(::parseAmount)
        data class Pending(val date: LocalDate, var desc: String, val amount: Long, val explicit: TransactionType?, val balance: Long?)
        val pending = mutableListOf<Pending>()
        // A date line whose amounts wrapped onto the next line(s)
        var open: Pair<LocalDate, String>? = null

        for (rawLine in lines) {
            if (skipLine.containsMatchIn(rawLine)) continue
            var line = rawLine
            var dm = dateToken.find(line)
            var startsWithDate = dm != null && dm.range.first <= 3
            val o = open
            if (!startsWithDate && o != null) {
                if (amountToken.find(line) == null) { open = o.first to (o.second + " " + line).take(200); continue }
                // Amounts arrived: treat as one line with the earlier date
                val dateText = o.first.toString()
                line = "$dateText ${o.second} $line"
                dm = dateToken.find(line); startsWithDate = true
                open = null
            } else if (startsWithDate) {
                open = null
            }
            if (startsWithDate) {
                val date = parseDate(dm!!.value) ?: continue
                val rest = line.substring(dm.range.last + 1)
                // Drop a second (value) date if present
                val rest2 = dateToken.find(rest)?.takeIf { it.range.first <= 3 }?.let { rest.substring(it.range.last + 1) } ?: rest
                val amounts = amountToken.findAll(rest2).toList()
                if (amounts.isEmpty()) { open = date to rest2.trim(); continue }
                val balanceTok = if (amounts.size >= 2) amounts.last() else null
                val amountTok = if (amounts.size >= 2) amounts[amounts.size - 2] else amounts.last()
                val desc = rest2.substring(0, amounts.first().range.first).trim().trimEnd('-', '|').trim()
                val explicit = when {
                    Regex("\\bdr\\b", RegexOption.IGNORE_CASE).containsMatchIn(amountTok.value) -> TransactionType.DEBIT
                    Regex("\\bcr\\b", RegexOption.IGNORE_CASE).containsMatchIn(amountTok.value) -> TransactionType.CREDIT
                    else -> null
                }
                var balance = balanceTok?.let { parseAmount(it.value) }
                if (balanceTok != null && Regex("\\bdr\\b", RegexOption.IGNORE_CASE).containsMatchIn(balanceTok.value)) balance = balance?.let { -it }
                val amount = parseAmount(amountTok.value)?.let { kotlin.math.abs(it) } ?: continue
                if (amount == 0L) continue
                pending += Pending(date, desc, amount, explicit, balance)
            } else if (pending.isNotEmpty() && amountToken.find(line) == null && line.length < 120) {
                // A wrapped description line
                val last = pending.last()
                if (last.desc.length < 160) last.desc = (last.desc + " " + line).trim()
            }
        }

        val rows = pending.map { p ->
            val type = p.explicit ?: run {
                val prev = prevBalance
                when {
                    p.balance != null && prev != null && p.balance == prev - p.amount -> TransactionType.DEBIT
                    p.balance != null && prev != null && p.balance == prev + p.amount -> TransactionType.CREDIT
                    p.balance != null && prev != null -> if (p.balance < prev) TransactionType.DEBIT else TransactionType.CREDIT
                    else -> guessType(p.desc)
                }
            }
            if (p.balance != null) prevBalance = p.balance
            StatementRow(p.date, p.desc, p.amount, type, p.balance)
        }
        val warnings = buildList {
            if (rows.isEmpty()) add(tr("Couldn't find transaction lines in this PDF. Scanned (image) statements can't be read — try the CSV/Excel download from net banking instead."))
        }
        return ParsedStatement(rows, detectBank(text), detectLast4(text.take(3000)), warnings, detectIsCreditCard(text))
    }

    private fun guessType(desc: String): TransactionType {
        val d = desc.lowercase()
        return if (listOf("salary", "credit", "refund", "interest", "reversal", "cashback", "by transfer", "deposit").any { d.contains(it) })
            TransactionType.CREDIT else TransactionType.DEBIT
    }

    // ─── Bank / account / merchant ──────────────────────────────────────────

    private val banks = linkedMapOf(
        "hdfc" to "HDFC", "icici" to "ICICI", "state bank" to "SBI", "sbi" to "SBI", "axis" to "Axis", "kotak" to "Kotak",
        "punjab national" to "PNB", "bank of baroda" to "Bank of Baroda", "canara" to "Canara", "union bank" to "Union Bank",
        "idfc" to "IDFC First", "indusind" to "IndusInd", "yes bank" to "Yes Bank", "federal" to "Federal",
        "au small" to "AU Bank", "rbl" to "RBL", "bank of india" to "Bank of India", "indian overseas" to "IOB",
        "central bank" to "Central Bank", "paytm" to "Paytm", "standard chartered" to "Standard Chartered",
        "citi" to "Citi", "hsbc" to "HSBC", "indian bank" to "Indian Bank", "uco" to "UCO", "bandhan" to "Bandhan"
    )

    fun detectBank(text: String): String? {
        // The bank's own name is in the header, so take whichever bank is mentioned first
        val t = text.take(4000).lowercase()
        return banks.entries
            .mapNotNull { (key, name) -> Regex("\\b" + Regex.escape(key) + "\\b").find(t)?.let { it.range.first to name } }
            .minByOrNull { it.first }?.second
    }

    private val creditCardDoc = Regex(
        "\\b(?:credit\\s*card|card\\s*(?:no|number)\\.?\\s*[:#-]?\\s*[x*\\d]{6,}|credit\\s+limit|minimum\\s+amount\\s+due|total\\s+amount\\s+due)\\b",
        RegexOption.IGNORE_CASE
    )
    fun detectIsCreditCard(text: String): Boolean = creditCardDoc.containsMatchIn(text.take(4000))

    private val accountNo = Regex("(?:(?:a/?c(?:count)?|card)\\.?\\s*(?:no|number|num)?\\.?\\s*[:#-]?\\s*)([x*\\d ]{4,24}\\d{4})\\b", RegexOption.IGNORE_CASE)

    fun detectLast4(text: String): String? = accountNo.find(text)?.groupValues?.get(1)?.filter(Char::isDigit)?.takeLast(4)

    private val noise = setOf(
        "UPI", "DR", "CR", "P2A", "P2M", "IMPS", "NEFT", "RTGS", "MMT", "INB", "IB", "BIL", "ONL", "NA", "TO", "BY", "FROM",
        "TRANSFER", "TRF", "PAYMENT", "PAY", "POS", "ECOM", "PUR", "ACH", "NACH", "MB", "SENT", "RECEIVED", "REV",
        "YESB", "HDFC", "ICIC", "SBIN", "UTIB", "KKBK", "PUNB", "BARB", "CNRB", "UBIN", "IDFB", "INDB", "FDRL", "PYTM", "AIRP", "IBKL"
    )

    /** Best guess at who the money went to / came from, from a narration like "UPI/DR/4123/SWIGGY/YESB/…". */
    fun merchantFrom(desc: String): String? {
        val d = desc.trim()
        if (Regex("\\b(?:atm|nwd|cash wdl|cash withdrawal)\\b", RegexOption.IGNORE_CASE).containsMatchIn(d)) return "ATM withdrawal"
        val tokens = d.split(Regex("[/|\\-:*]+|\\s{2,}")).map { it.trim() }.filter { it.isNotEmpty() }
        val pick = tokens.firstOrNull { t ->
            val up = t.uppercase()
            val words = up.split(' ').filter { it.isNotBlank() }
            up !in noise && !words.all { it in noise } && t.count(Char::isLetter) >= 3 && !t.contains('@') &&
                !Regex("^[A-Z]{4}0[A-Z0-9]{6}$").matches(up) && // IFSC
                !Regex("^[A-Z]{2,4}\\d+$").matches(up) &&       // ref codes like N123456
                !Regex("^X+\\d+$").matches(up)
        } ?: tokens.firstOrNull { it.contains('@') }?.substringBefore('@')
        return pick?.replace(Regex("\\s+"), " ")?.take(40)?.lowercase()
            ?.split(" ")?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
            ?.takeIf { it.isNotBlank() }
    }
}
