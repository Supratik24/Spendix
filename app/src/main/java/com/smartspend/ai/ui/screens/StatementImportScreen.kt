package com.smartspend.ai.ui.screens

import com.smartspend.ai.i18n.tr

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.statement.ImportPreview
import com.smartspend.ai.statement.PasswordNeededException
import com.smartspend.ai.statement.StatementImporter
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.label
import com.smartspend.ai.ui.theme.IncomeGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter

/** Pick a CSV or PDF bank statement, review what's new, import it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatementImportScreen(onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<android.net.Uri?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<ImportPreview?>(null) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var askPassword by remember { mutableStateOf<Boolean?>(null) } // null = no dialog, true = previous attempt was wrong

    fun load(password: String? = null) {
        val u = uri ?: return
        loading = true; error = null
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { StatementImporter.preview(context, u, password) } }
            loading = false
            result.onSuccess { p ->
                preview = p
                selected = p.candidates.indices.filter { !p.candidates[it].duplicate }.toSet()
            }.onFailure { e ->
                if (e is PasswordNeededException) askPassword = e.wrongPassword
                else error = e.message ?: tr("Couldn't read this file")
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) { uri = picked; preview = null; load() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(tr("Import bank statement")) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back")) } }
            )
        },
        bottomBar = {
            preview?.let { p ->
                if (p.candidates.isNotEmpty()) Surface(tonalElevation = 3.dp) {
                    Button(
                        enabled = selected.isNotEmpty() && !loading,
                        onClick = {
                            loading = true
                            scope.launch {
                                val n = withContext(Dispatchers.IO) { StatementImporter.import(context, selected.sorted().map { p.candidates[it].txn }) }
                                loading = false
                                android.widget.Toast.makeText(context, tr("Imported %1\$s transactions", n), android.widget.Toast.LENGTH_LONG).show()
                                onBack()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)
                    ) { Text(tr("Import %1\$s transactions", selected.size)) }
                }
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (preview == null) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        tr("Bring in history from before you installed Spendix, or from accounts that don't send SMS."),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        tr("Download a statement from your bank's net banking or app as CSV (best) or PDF. Password-protected PDFs work too ") +
                            tr("— your bank's email usually says what the password is. Excel files: save as CSV first."),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        tr("Transactions already in the app (same amount and date) are left unticked, so nothing is counted twice."),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { picker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/pdf", "application/octet-stream", "application/vnd.ms-excel")) },
                        enabled = !loading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(tr("Choose statement file"))
                    }
                    if (loading) Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp)); Text(tr("Reading statement…"))
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            } else {
                val p = preview!!
                val newCount = p.candidates.count { !it.duplicate }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tr("%1\$s%2\$s · %3\$s transactions found", p.bank, p.accountLast4?.let { " ••$it" } ?: "", p.candidates.size),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold
                    )
                    if (p.candidates.isNotEmpty()) {
                        val first = p.candidates.minOf { it.row.date }
                        val last = p.candidates.maxOf { it.row.date }
                        val f = DateTimeFormatter.ofPattern("d MMM yyyy")
                        Text(
                            tr("%1\$s – %2\$s · %3\$s new · %4\$s already in the app", first.format(f), last.format(f), newCount, p.candidates.size - newCount),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    p.warnings.forEach { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Row {
                        TextButton(onClick = { selected = p.candidates.indices.toSet() }) { Text(tr("Select all")) }
                        TextButton(onClick = { selected = p.candidates.indices.filter { !p.candidates[it].duplicate }.toSet() }) { Text(tr("Only new")) }
                        TextButton(onClick = { preview = null; uri = null }) { Text(tr("Other file")) }
                    }
                }
                LazyColumn(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    items(p.candidates.indices.toList()) { i ->
                        val c = p.candidates[i]
                        val isCredit = c.row.type == TransactionType.CREDIT
                        Row(
                            Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Checkbox) { selected = if (i in selected) selected - i else selected + i }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = i in selected, onCheckedChange = { selected = if (it) selected + i else selected - i })
                            Column(Modifier.weight(1f)) {
                                Text(c.txn.merchant ?: c.row.description.take(40), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(
                                        c.row.date.format(DateTimeFormatter.ofPattern("d MMM yy")),
                                        c.txn.category.label(),
                                        if (c.duplicate) tr("Already in app") else null
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (c.duplicate) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(c.row.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                (if (isCredit) "+" else "−") + "₹" + formatMoney(c.row.amountPaise),
                                fontWeight = FontWeight.Bold,
                                color = if (isCredit) IncomeGreen else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }

    askPassword?.let { wrong ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { askPassword = null },
            title = { Text(tr("PDF password")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (wrong) tr("That password didn't work. Try again.") else tr("This statement is locked. Banks often use part of your name and date of birth, or your customer ID — check the email it came with."),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        pw, { pw = it }, singleLine = true, label = { Text(tr("Password")) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Text(tr("The password is only used to open the file and isn't saved."), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(enabled = pw.isNotEmpty(), onClick = { askPassword = null; load(pw) }) { Text(tr("Open")) } },
            dismissButton = { TextButton(onClick = { askPassword = null }) { Text(tr("Cancel")) } }
        )
    }
}
