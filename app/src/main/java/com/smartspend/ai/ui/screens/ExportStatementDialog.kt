package com.smartspend.ai.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.domain.yearMonth
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.utils.ExportUtils
import com.smartspend.ai.utils.StatementLabels
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.YearMonth

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportStatementDialog(
    transactions: List<Transaction>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val cycleOptions = remember {
        val current = BillingCycle.current()
        buildList<Pair<YearMonth?, String>> {
            for (i in 0 until 12) {
                val c = current.minusMonths(i.toLong())
                add(c to BillingCycle.label(c))
            }
            add(null to tr("All Time"))
        }
    }
    var selectedCycleIndex by remember { mutableStateOf(0) }
    var isPdf by remember { mutableStateOf(true) }
    var isExporting by remember { mutableStateOf(false) }

    val selectedOption = cycleOptions[selectedCycleIndex]
    val filtered = remember(transactions, selectedOption.first) {
        val target = selectedOption.first
        if (target == null) transactions else transactions.filter { it.yearMonth() == target }
    }

    val statementTitle = tr("Spendix Statement - %1\$s", selectedOption.second)
    val labels = StatementLabels(
        date = tr("Date"),
        merchant = tr("Merchant"),
        category = tr("Category"),
        amount = tr("Amount"),
        summary = tr("Summary"),
        totalSpend = tr("Total Spend"),
        totalIncome = tr("Total Income"),
        netFlow = tr("Net Cashflow"),
        transfersNote = tr("Transfers excluded"),
        unknownMerchant = tr("Unknown"),
        transferTag = tr("Transfer")
    )

    fun handleExportUri(uri: android.net.Uri?, pdfMode: Boolean) {
        if (uri == null) return
        scope.launch {
            isExporting = true
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = context.contentResolver.openOutputStream(uri)
                        ?: error(tr("Could not open destination file."))
                    stream.use { os ->
                        if (pdfMode) {
                            ExportUtils.writePdf(filtered, statementTitle, os, labels).getOrThrow()
                        } else {
                            ExportUtils.writeCsv(filtered, os).getOrThrow()
                        }
                    }
                }
            }
            isExporting = false
            result.onSuccess { count ->
                android.widget.Toast.makeText(
                    context,
                    tr("Statement exported (%1\$s transactions)", count),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                if (pdfMode) {
                    runCatching {
                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/pdf")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(Intent.createChooser(viewIntent, tr("Open Statement")))
                    }
                }
                onDismiss()
            }.onFailure { err ->
                android.widget.Toast.makeText(
                    context,
                    tr("Export failed: %1\$s", err.message ?: ""),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri -> handleExportUri(uri, pdfMode = true) }

    val csvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> handleExportUri(uri, pdfMode = false) }

    AlertDialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        title = { Text(tr("Export Statement")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(tr("Choose period and format:"))

                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { if (!isExporting) expanded = !expanded }
                ) {
                    OutlinedTextField(
                        value = selectedOption.second,
                        onValueChange = {},
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                        modifier = Modifier
                            .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                            .fillMaxWidth()
                    )
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        cycleOptions.forEachIndexed { index, option ->
                            DropdownMenuItem(
                                text = { Text(option.second) },
                                onClick = {
                                    selectedCycleIndex = index
                                    expanded = false
                                }
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isPdf,
                        onClick = { isPdf = true },
                        enabled = !isExporting,
                        label = { Text(tr("PDF")) }
                    )
                    FilterChip(
                        selected = !isPdf,
                        onClick = { isPdf = false },
                        enabled = !isExporting,
                        label = { Text(tr("CSV")) }
                    )
                }

                Text(
                    text = tr("%1\$s transactions in this period", filtered.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (isExporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isExporting,
                onClick = {
                    if (filtered.isEmpty()) {
                        android.widget.Toast.makeText(
                            context,
                            tr("No transactions found for this period."),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        val slug = selectedOption.first?.toString() ?: "All_Time"
                        val ext = if (isPdf) "pdf" else "csv"
                        val fileName = "Spendix_Statement_${slug}.$ext"
                        if (isPdf) pdfLauncher.launch(fileName) else csvLauncher.launch(fileName)
                    }
                }
            ) {
                Text(if (isPdf) tr("Export PDF") else tr("Export CSV"))
            }
        },
        dismissButton = {
            TextButton(enabled = !isExporting, onClick = onDismiss) {
                Text(tr("Cancel"))
            }
        }
    )
}
