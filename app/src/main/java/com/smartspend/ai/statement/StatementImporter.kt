package com.smartspend.ai.statement

import com.smartspend.ai.i18n.tr

import android.content.Context
import android.net.Uri
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionRepository
import com.smartspend.ai.data.TransactionSource
import com.smartspend.ai.sms.Categorizer
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.security.MessageDigest
import java.time.ZoneId
import kotlin.math.abs

/** A statement row ready to import, with whether it looks like something already in the app. */
data class ImportCandidate(val row: StatementRow, val txn: Transaction, val duplicate: Boolean)

data class ImportPreview(
    val fileName: String,
    val bank: String,
    val accountLast4: String?,
    val candidates: List<ImportCandidate>,
    val warnings: List<String>
)

class PasswordNeededException(val wrongPassword: Boolean) : Exception(tr("This PDF is password protected"))

object StatementImporter {
    private const val DAY = 86_400_000L

    /** Reads a CSV or PDF statement and works out which rows are new. */
    suspend fun preview(context: Context, uri: Uri, password: String? = null): ImportPreview {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "statement"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: error(tr("Couldn't open the file"))
        val isPdf = bytes.size > 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "%PDF"
        val isExcel = name.endsWith(".xls", true) || name.endsWith(".xlsx", true) ||
            (bytes.size > 4 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte()) ||
            (bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())
        if (isExcel) error(tr("Excel files aren't supported yet. Open it in Excel or Google Sheets and save as CSV, then import that."))

        val parsed = if (isPdf) StatementParser.parsePdfText(pdfText(context, bytes, password))
        else StatementParser.parseCsv(bytes.toString(Charsets.UTF_8))

        val bank = parsed.bank ?: tr("Bank")
        val repo = TransactionRepository.from(context)
        val existing = repo.getAll()
        val deleted = repo.deletedIndex()
        val zone = ZoneId.systemDefault()
        val candidates = parsed.rows.map { row ->
            val txn = toTransaction(row, bank, parsed.accountLast4, zone, parsed.isCreditCard)
            val dup = deleted.matches(txn) || existing.any { e ->
                e.fingerprint == txn.fingerprint ||
                    (e.type == txn.type && e.amountPaise == txn.amountPaise && abs(e.occurredAt - txn.occurredAt) <= DAY + DAY / 2)
            }
            ImportCandidate(row, txn, dup)
        }
        return ImportPreview(name, bank, parsed.accountLast4, candidates, parsed.warnings)
    }

    private fun pdfText(context: Context, bytes: ByteArray, password: String?): String {
        PDFBoxResourceLoader.init(context.applicationContext)
        val doc = try {
            if (password.isNullOrEmpty()) PDDocument.load(bytes) else PDDocument.load(bytes, password)
        } catch (e: InvalidPasswordException) {
            throw PasswordNeededException(wrongPassword = !password.isNullOrEmpty())
        }
        return doc.use { d ->
            PDFTextStripper().apply { sortByPosition = true }.getText(d)
        }
    }

    fun toTransaction(row: StatementRow, bank: String, last4: String?, zone: ZoneId = ZoneId.systemDefault(), isCreditCard: Boolean = false): Transaction {
        val merchant = StatementParser.merchantFrom(row.description)
        val body = buildString {
            if (last4 != null) {
                if (isCreditCard) append("Credit Card XX").append(last4).append(": ")
                else append("A/c XX").append(last4).append(": ")
            }
            append(row.description)
            if (row.balancePaise != null) append(". Avl Bal Rs ").append(java.math.BigDecimal(row.balancePaise).movePointLeft(2).toPlainString())
        }
        val occurredAt = row.date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val fp = sha256("stmt|$bank|$last4|${row.date}|${row.type}|${row.amountPaise}|${row.balancePaise}|${row.description}")
        return Transaction(
            amountPaise = row.amountPaise,
            type = row.type,
            category = Categorizer.classify(merchant, body, row.type),
            merchant = merchant,
            occurredAt = occurredAt,
            source = TransactionSource.STATEMENT,
            sender = "STMT-" + bank.uppercase().replace(Regex("[^A-Z]"), ""),
            fingerprint = fp,
            isCreditCard = isCreditCard,
            refId = row.ref,
            rawBody = body,
            accountSuffix = last4
        )
    }

    /** Saves the chosen rows; returns how many were added. */
    suspend fun import(context: Context, txns: List<Transaction>): Int {
        val repo = TransactionRepository.from(context)
        var added = 0
        txns.forEach { t -> if (repo.save(repo.applyMerchantRule(t)) > 0) added++ }
        repo.reclassify()
        com.smartspend.ai.work.Alerts.onTransactionsChanged(context)
        return added
    }

    private fun sha256(value: String) = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray()).joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
}
