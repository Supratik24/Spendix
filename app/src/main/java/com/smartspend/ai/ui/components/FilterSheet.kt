package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.domain.AccountsAnalyzer
import com.smartspend.ai.ui.model.AdvancedFilter
import com.smartspend.ai.ui.model.SortOrder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Bottom sheet with the extra Activity filters: dates, tags, accounts, payment mode, amount, sort, transfers. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilterSheet(
    current: AdvancedFilter,
    transactions: List<Transaction>,
    onApply: (AdvancedFilter) -> Unit,
    onDismiss: () -> Unit,
    nicknames: Map<String, String> = emptyMap()
) {
    var draft by remember { mutableStateOf(current) }
    var minText by remember { mutableStateOf(current.minPaise?.let { (it / 100).toString() } ?: "") }
    var maxText by remember { mutableStateOf(current.maxPaise?.let { (it / 100).toString() } ?: "") }
    var pickingDate by remember { mutableStateOf<String?>(null) } // "from" | "to"

    val allTags = remember(transactions) {
        transactions.flatMap { t -> t.tags?.split(",")?.map { it.trim() }.orEmpty() }
            .filter { it.isNotBlank() }.groupingBy { it }.eachCount()
            .entries.sortedByDescending { it.value }.map { it.key }.take(20)
    }
    val accounts = remember(transactions) { AccountsAnalyzer.summarize(transactions).take(10) }
    val dateFmt = remember { DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Filters"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = { draft = AdvancedFilter(); minText = ""; maxText = "" }) { Text(tr("Reset")) }
            }

            Section(tr("Date range")) {
                Text(
                    tr("Overrides the month picker while set."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickingDate = "from" }, modifier = Modifier.weight(1f)) {
                        Text(draft.fromDate?.format(dateFmt) ?: tr("From"))
                    }
                    OutlinedButton(onClick = { pickingDate = "to" }, modifier = Modifier.weight(1f)) {
                        Text(draft.toDate?.format(dateFmt) ?: tr("To"))
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = LocalDate.now()
                    listOf(
                        tr("Last 7 days") to (today.minusDays(6) to today),
                        tr("Last 30 days") to (today.minusDays(29) to today),
                        tr("Last 3 months") to (today.minusMonths(3).plusDays(1) to today),
                        tr("This year") to (today.withDayOfYear(1) to today)
                    ).forEach { (label, range) ->
                        AssistChip(onClick = { draft = draft.copy(fromDate = range.first, toDate = range.second) }, label = { Text(label) })
                    }
                    if (draft.hasDateRange) AssistChip(onClick = { draft = draft.copy(fromDate = null, toDate = null) }, label = { Text(tr("Clear dates")) })
                }
            }

            Section(tr("Payment mode")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaymentMode.entries.forEach { mode ->
                        val on = mode in draft.paymentModes
                        FilterChip(
                            selected = on,
                            onClick = { draft = draft.copy(paymentModes = if (on) draft.paymentModes - mode else draft.paymentModes + mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            if (accounts.isNotEmpty()) Section(tr("Account")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { acc ->
                        val on = acc.key in draft.accounts
                        FilterChip(
                            selected = on,
                            onClick = { draft = draft.copy(accounts = if (on) draft.accounts - acc.key else draft.accounts + acc.key) },
                            label = { Text(com.smartspend.ai.domain.AccountNicknames.display(acc, nicknames)) }
                        )
                    }
                }
            }

            if (allTags.isNotEmpty()) Section(tr("Tags")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    allTags.forEach { tag ->
                        val on = tag in draft.tags
                        FilterChip(
                            selected = on,
                            onClick = { draft = draft.copy(tags = if (on) draft.tags - tag else draft.tags + tag) },
                            label = { Text("#$tag") }
                        )
                    }
                }
            }

            Section(tr("Amount (₹)")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minText, onValueChange = { minText = it.filter(Char::isDigit) },
                        label = { Text(tr("Min")) }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        value = maxText, onValueChange = { maxText = it.filter(Char::isDigit) },
                        label = { Text(tr("Max")) }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                }
            }

            Section(tr("Sort by")) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortOrder.entries.forEach { order ->
                        FilterChip(selected = draft.sort == order, onClick = { draft = draft.copy(sort = order) }, label = { Text(order.label) })
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Show transfers"), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        tr("Moves between your own accounts and ATM withdrawals"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = draft.showTransfers, onCheckedChange = { draft = draft.copy(showTransfers = it) })
            }

            Button(
                onClick = {
                    var minP = minText.toLongOrNull()?.times(100)
                    var maxP = maxText.toLongOrNull()?.times(100)
                    if (minP != null && maxP != null && minP > maxP) { val t = minP; minP = maxP; maxP = t }
                    var from = draft.fromDate
                    var to = draft.toDate
                    if (from != null && to != null && from.isAfter(to)) { val t = from; from = to; to = t }
                    onApply(draft.copy(minPaise = minP, maxPaise = maxP, fromDate = from, toDate = to))
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(tr("Apply")) }
        }
    }

    pickingDate?.let { which ->
        val initial = (if (which == "from") draft.fromDate else draft.toDate) ?: LocalDate.now()
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = null },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val d = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        draft = if (which == "from") draft.copy(fromDate = d) else draft.copy(toDate = d)
                    }
                    pickingDate = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = null }) { Text(tr("Cancel")) } }
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        content()
    }
}

/** Summary line under the search bar, e.g. "3 filters · Highest amount". */
fun AdvancedFilter.describe(): String {
    val f = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
    return buildList {
        if (hasDateRange) add("${fromDate?.format(f) ?: tr("…")} – ${toDate?.format(f) ?: tr("…")}")
        if (paymentModes.isNotEmpty()) add(paymentModes.joinToString { it.label })
        if (accounts.isNotEmpty()) add(if (accounts.size == 1) tr("1 account") else tr("%1\$s accounts", accounts.size))
        if (tags.isNotEmpty()) add(tags.joinToString { "#$it" })
        if (minPaise != null || maxPaise != null) add(tr("₹%1\$s–%2\$s", minPaise?.div(100) ?: 0, maxPaise?.div(100)?.toString() ?: "∞"))
        if (sort != SortOrder.NEWEST) add(sort.label)
        if (!showTransfers) add(tr("No transfers"))
    }.joinToString(" · ")
}
