package com.smartspend.ai.utils

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.RefundLinker
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.label
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StatementLabels(
    val date: String = "Date",
    val merchant: String = "Merchant",
    val category: String = "Category",
    val amount: String = "Amount",
    val summary: String = "Summary",
    val totalSpend: String = "Total Spend",
    val totalIncome: String = "Total Income",
    val netFlow: String = "Net Cashflow",
    val transfersNote: String = "Transfers excluded",
    val unknownMerchant: String = "Unknown",
    val transferTag: String = "Transfer"
)

object ExportUtils {

    fun writePdf(
        transactions: List<Transaction>,
        title: String,
        outputStream: OutputStream,
        labels: StatementLabels = StatementLabels()
    ): Result<Int> = runCatching {
        val sorted = transactions.sortedBy { it.occurredAt }
        val links = RefundLinker.link(sorted)
        val refunded = RefundLinker.refundedByPurchase(sorted, links)

        val pdfDocument = PdfDocument()
        try {
            val pageWidth = 595
            val pageHeight = 842
            val leftMargin = 40f
            val rightMargin = 555f
            val dateX = 40f
            val merchantX = 112f
            val categoryX = 325f

            val titlePaint = Paint().apply {
                color = Color.BLACK
                textSize = 18f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerPaint = Paint().apply {
                color = Color.BLACK
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val headerRightPaint = Paint(headerPaint).apply {
                textAlign = Paint.Align.RIGHT
            }
            val textPaint = Paint().apply {
                color = Color.DKGRAY
                textSize = 11f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            }
            val amountPaint = Paint(textPaint).apply {
                textAlign = Paint.Align.RIGHT
            }
            val linePaint = Paint().apply {
                color = Color.LTGRAY
                strokeWidth = 1f
            }

            var pageNumber = 1
            var pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            var page = pdfDocument.startPage(pageInfo)
            var canvas = page.canvas
            var y = 48f

            fun drawTableHeader() {
                canvas.drawText(labels.date, dateX, y, headerPaint)
                canvas.drawText(labels.merchant, merchantX, y, headerPaint)
                canvas.drawText(labels.category, categoryX, y, headerPaint)
                canvas.drawText(labels.amount, rightMargin, y, headerRightPaint)
                y += 8f
                canvas.drawLine(leftMargin, y, rightMargin, y, linePaint)
                y += 18f
            }

            fun nextPage(withTableHeader: Boolean) {
                pdfDocument.finishPage(page)
                pageNumber++
                pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                page = pdfDocument.startPage(pageInfo)
                canvas = page.canvas
                y = 48f
                if (withTableHeader) drawTableHeader()
            }

            canvas.drawText(truncateToWidth(title, titlePaint, rightMargin - leftMargin), leftMargin, y, titlePaint)
            y += 28f
            drawTableHeader()

            val dateFormat = SimpleDateFormat("dd MMM yy", Locale.getDefault())
            var totalSpendPaise = 0L
            var totalIncomePaise = 0L
            var transferCount = 0

            for (tx in sorted) {
                if (tx.isTransfer) {
                    transferCount++
                } else if (tx.isSpend) {
                    val net = (tx.ownSharePaise() - (refunded[tx.id] ?: 0L)).coerceAtLeast(0L)
                    totalSpendPaise += net
                } else if (tx.isIncome) {
                    totalIncomePaise += tx.ownSharePaise()
                }

                if (y > pageHeight - 52f) {
                    nextPage(withTableHeader = true)
                }

                val dateStr = dateFormat.format(Date(tx.occurredAt))
                val merchantRaw = tx.merchant?.takeIf { it.isNotBlank() } ?: labels.unknownMerchant
                val merchantStr = if (tx.isTransfer) "$merchantRaw [${labels.transferTag}]" else merchantRaw
                val categoryStr = tx.customCategory?.takeIf { it.isNotBlank() } ?: tx.category.label()

                val own = tx.ownSharePaise()
                val amountStr = formatMoney(own)
                val prefix = when {
                    tx.isTransfer -> "↔ ₹"
                    tx.type == TransactionType.DEBIT -> "-₹"
                    else -> "+₹"
                }

                textPaint.color = when {
                    tx.isTransfer -> Color.GRAY
                    tx.type == TransactionType.DEBIT -> Color.DKGRAY
                    else -> Color.parseColor("#2E7D32")
                }
                amountPaint.color = textPaint.color

                canvas.drawText(dateStr, dateX, y, textPaint)
                canvas.drawText(truncateToWidth(merchantStr, textPaint, 205f), merchantX, y, textPaint)
                canvas.drawText(truncateToWidth(categoryStr, textPaint, 120f), categoryX, y, textPaint)
                canvas.drawText("$prefix$amountStr", rightMargin, y, amountPaint)
                y += 18f
            }

            if (y > pageHeight - 125f) {
                nextPage(withTableHeader = false)
            }

            y += 8f
            canvas.drawLine(leftMargin, y, rightMargin, y, linePaint)
            y += 24f

            titlePaint.textSize = 15f
            canvas.drawText(labels.summary, leftMargin, y, titlePaint)
            y += 22f

            textPaint.color = Color.DKGRAY
            canvas.drawText("${labels.totalSpend}: ₹${formatMoney(totalSpendPaise)}", leftMargin, y, textPaint)
            y += 18f

            textPaint.color = Color.parseColor("#2E7D32")
            canvas.drawText("${labels.totalIncome}: ₹${formatMoney(totalIncomePaise)}", leftMargin, y, textPaint)
            y += 18f

            val netFlow = totalIncomePaise - totalSpendPaise
            textPaint.color = if (netFlow >= 0) Color.parseColor("#2E7D32") else Color.parseColor("#C62828")
            val netPrefix = if (netFlow >= 0) "+₹" else "-₹"
            canvas.drawText("${labels.netFlow}: $netPrefix${formatMoney(kotlin.math.abs(netFlow))}", leftMargin, y, textPaint)
            if (transferCount > 0) {
                y += 18f
                textPaint.color = Color.GRAY
                canvas.drawText("${labels.transfersNote}: $transferCount", leftMargin, y, textPaint)
            }

            pdfDocument.finishPage(page)
            pdfDocument.writeTo(outputStream)
        } finally {
            pdfDocument.close()
        }
        sorted.size
    }

    fun writeCsv(transactions: List<Transaction>, outputStream: OutputStream): Result<Int> = runCatching {
        val sorted = transactions.sortedBy { it.occurredAt }
        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        BufferedWriter(OutputStreamWriter(outputStream, StandardCharsets.UTF_8)).use { writer ->
            writer.write("\uFEFF")
            writer.write("Date,Merchant,Category,Type,Amount (INR),Own Share (INR),Payment Mode,Account,Tags,Notes\n")
            for (tx in sorted) {
                val typeLabel = if (tx.isTransfer) "TRANSFER" else tx.type.name
                val catLabel = tx.customCategory?.takeIf { it.isNotBlank() } ?: tx.category.label()
                val fullAmount = String.format(Locale.US, "%.2f", tx.amountPaise / 100.0)
                val ownAmount = String.format(Locale.US, "%.2f", tx.ownSharePaise() / 100.0)
                val fields = listOf(
                    dateFormat.format(Date(tx.occurredAt)),
                    tx.merchant ?: "",
                    catLabel,
                    typeLabel,
                    fullAmount,
                    ownAmount,
                    tx.paymentMode?.label ?: "",
                    tx.accountSuffix ?: "",
                    tx.tags ?: "",
                    tx.notes ?: ""
                )
                writer.write(fields.joinToString(",") { csvEscape(it) })
                writer.write("\n")
            }
        }
        sorted.size
    }

    private fun csvEscape(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
    }

    private fun truncateToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "…"
        var end = text.length
        while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
            end--
        }
        return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
    }
}
