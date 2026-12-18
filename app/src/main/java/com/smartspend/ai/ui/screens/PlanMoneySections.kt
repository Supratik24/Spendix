package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.animatedFraction

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.*
import com.smartspend.ai.domain.*
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.dialogs.CategoryDropdown
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.viewmodel.SpendViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dayFmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
private fun rupees(paise: Long) = (if (paise < 0) "−₹" else "₹") + formatMoney(kotlin.math.abs(paise))
private fun parsePaise(text: String): Long? =
    text.trim().replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }
private fun paiseText(paise: Long?) = paise?.let { java.math.BigDecimal(it).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: ""

// ─── Overall monthly budget ─────────────────────────────────────────────────

@Composable
internal fun OverallBudgetCard(state: SpendUiState, viewModel: SpendViewModel) {
    var showDialog by remember { mutableStateOf(false) }
    val base = state.overallBudgetPaise
    if (base == null) {
        PlanCard(onClick = { showDialog = true }) {
            Text(tr("Set a monthly spending limit"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                tr("One limit for everything you spend this month, with an optional rollover of what you didn't use last month."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        val cycle = BillingCycle.current()
        val b = remember(state.transactions, base, state.budgetRollover, state.cycleStartDay) {
            OverallBudgetMath.compute(state.transactions, cycle, base, state.budgetRollover)
        }
        val over = b.remainingPaise < 0
        PlanCard(onClick = { showDialog = true }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Monthly budget"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        tr("%1\$s of %2\$s", rupees(b.spentPaise), rupees(b.limitPaise)) +
                            if (b.rolloverPaise > 0) tr(" (incl. %1\$s rolled over)", rupees(b.rolloverPaise)) else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    if (over) tr("%1\$s over", rupees(-b.remainingPaise)) else tr("%1\$s left", rupees(b.remainingPaise)),
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(8.dp))
            val animFill2 = animatedFraction((b.fraction.coerceIn(0f, 1f)).toFloat())
            LinearProgressIndicator(
                progress = { animFill2 },
                modifier = Modifier.fillMaxWidth(),
                color = when {
                    b.fraction >= 1f -> MaterialTheme.colorScheme.error
                    b.fraction >= 0.8f -> Color(0xFFE08A00)
                    else -> MaterialTheme.colorScheme.primary
                }
            )
            if (!over) {
                Spacer(Modifier.height(6.dp))
                Text(
                    tr("About %1\$s a day for the next %2\$s days", rupees(OverallBudgetMath.perDayLeft(b, BillingCycle.daysLeft())), BillingCycle.daysLeft()),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showDialog) {
        var amount by remember { mutableStateOf(paiseText(base)) }
        var rollover by remember { mutableStateOf(state.budgetRollover) }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(tr("Monthly budget")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AmountField(amount, { amount = it }, tr("Limit for all spending"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tr("Roll over unused amount"), style = MaterialTheme.typography.bodyLarge)
                            Text(tr("Last month's leftover is added to this month"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = rollover, onCheckedChange = { rollover = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = parsePaise(amount) != null, onClick = { viewModel.setOverallBudget(amount, rollover); showDialog = false }) { Text(tr("Save")) }
            },
            dismissButton = {
                Row {
                    if (base != null) TextButton(onClick = { viewModel.setOverallBudget(null, false); showDialog = false }) { Text(tr("Remove")) }
                    TextButton(onClick = { showDialog = false }) { Text(tr("Cancel")) }
                }
            }
        )
    }
}


// ─── Net worth ──────────────────────────────────────────────────────────────

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun NetWorthSection(state: SpendUiState, viewModel: SpendViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cashAdjust = remember(state.transactions) {
        context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE).getLong("cash_adjust_paise", 0L)
    }
    val nw = remember(state.transactions, state.assets, state.loans, state.ious, state.cardBills, cashAdjust) {
        NetWorthMath.compute(state.transactions, state.assets, state.loans, state.ious, state.cardBills, cashAdjust)
    }
    var expanded by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Asset?>(null) }
    var adding by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(tr("Net worth"), Icons.Rounded.AccountBalanceWallet, action = tr("Add") to { adding = true })
        PlanCard(onClick = { expanded = !expanded }) {
            Text(rupees(nw.netPaise), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                tr("Own %1\$s · owe %2\$s", rupees(nw.assetsPaise), rupees(nw.liabilitiesPaise)) + if (expanded) "" else tr(" · tap for details"),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                if (nw.lines.isEmpty()) Text(tr("Nothing yet. Bank balances from SMS, cash, loans and things you add show up here."), style = MaterialTheme.typography.bodySmall)
                nw.lines.sortedWith(compareBy({ it.isLiability }, { -it.valuePaise })).forEach { line ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(line.label, style = MaterialTheme.typography.bodyMedium)
                            line.note?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        Text(
                            (if (line.isLiability) "−" else "") + rupees(line.valuePaise),
                            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                            color = if (line.isLiability) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (state.assets.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(tr("Tap to update a value:"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.assets.forEach { a -> AssistChip(onClick = { editing = a }, label = { Text(a.name) }) }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        AssetDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { viewModel.saveAsset(it); adding = false; editing = null },
            onDelete = editing?.let { a -> { viewModel.deleteAsset(a.id); editing = null } }
        )
    }
}

@Composable
private fun AssetDialog(initial: Asset?, onDismiss: () -> Unit, onSave: (Asset) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var kind by remember { mutableStateOf(initial?.kind ?: AssetKind.INVESTMENT) }
    var value by remember { mutableStateOf(paiseText(initial?.valuePaise)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("Add to net worth") else tr("Update %1\$s", initial.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("Name (e.g. Zerodha, PPF, Gold)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                ChipRow(AssetKind.entries, kind, { it.label }) { kind = it }
                AmountField(value, { value = it }, if (kind.isLiability) tr("Amount owed") else tr("Current value"))
                Text(
                    tr("Bank balances, cash, loans, IOUs and card bills are added automatically."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && parsePaise(value) != null, onClick = {
                onSave((initial ?: Asset(name = name, kind = kind, valuePaise = 0)).copy(name = name.trim(), kind = kind, valuePaise = parsePaise(value)!!))
            }) { Text(tr("Save")) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Delete")) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        }
    )
}

// ─── Scheduled entries ──────────────────────────────────────────────────────

@Composable
internal fun ScheduledSection(state: SpendUiState, viewModel: SpendViewModel) {
    var editing by remember { mutableStateOf<ScheduledTxn?>(null) }
    var adding by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            tr("Scheduled entries"), Icons.Rounded.Schedule,
            subtitle = tr("Added automatically on the day: rent in cash, maid salary, pocket money"),
            action = tr("Add") to { adding = true }
        )
        if (state.scheduled.isEmpty()) EmptyHint(tr("Things SMS never shows can be added for you every month. Tap Add to set one up."))
        state.scheduled.forEach { s ->
            PlanCard(onClick = { editing = s }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            tr("%1\$s on day %2\$s · ", Schedules.intervalLabel(s.intervalMonths), s.dayOfMonth) +
                                if (s.active) tr("next %1\$s", LocalDate.ofEpochDay(s.nextDate).format(dayFmt)) else tr("paused"),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        (if (s.type == TransactionType.CREDIT) "+" else "") + rupees(s.amountPaise),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
                    )
                    Switch(checked = s.active, onCheckedChange = { on ->
                        val next = if (on) Schedules.firstDate(LocalDate.now(), s.dayOfMonth).toEpochDay() else s.nextDate
                        viewModel.saveScheduled(s.copy(active = on, nextDate = next))
                    }, modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    if (adding || editing != null) {
        ScheduledDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { viewModel.saveScheduled(it); adding = false; editing = null },
            onDelete = editing?.let { s -> { viewModel.deleteScheduled(s.id); editing = null } }
        )
    }
}

@Composable
private fun ScheduledDialog(initial: ScheduledTxn?, onDismiss: () -> Unit, onSave: (ScheduledTxn) -> Unit, onDelete: (() -> Unit)?) {
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var amount by remember { mutableStateOf(paiseText(initial?.amountPaise)) }
    var type by remember { mutableStateOf(initial?.type ?: TransactionType.DEBIT) }
    var category by remember { mutableStateOf(initial?.category ?: Category.BILLS) }
    var custom by remember { mutableStateOf(initial?.customCategory) }
    var mode by remember { mutableStateOf(initial?.paymentMode ?: PaymentMode.CASH) }
    var day by remember { mutableStateOf((initial?.dayOfMonth ?: LocalDate.now().dayOfMonth.coerceAtMost(28)).toString()) }
    var interval by remember { mutableStateOf(initial?.intervalMonths ?: 1) }
    val dayInt = day.toIntOrNull()?.takeIf { it in 1..28 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("New scheduled entry") else tr("Edit %1\$s", initial.label)) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.verticalScrollCompat()
            ) {
                OutlinedTextField(label, { label = it }, label = { Text(tr("Name (e.g. Rent, Maid)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(amount, { amount = it }, tr("Amount"))
                ChipRow(listOf(TransactionType.DEBIT, TransactionType.CREDIT), type, { if (it == TransactionType.DEBIT) tr("Expense") else tr("Income") }) { nextType ->
                    if (nextType != type) {
                        type = nextType
                        custom = null
                        category = if (nextType == TransactionType.CREDIT) Category.INCOME else Category.BILLS
                    }
                }
                CategoryDropdown(selected = category, selectedCustom = custom, isCredit = type == TransactionType.CREDIT, onSelect = { c, cc, t -> category = c; custom = cc; type = t })
                ChipRow(listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.NETBANKING, PaymentMode.CARD), mode, { it.label }) { mode = it }
                OutlinedTextField(
                    day, { day = it.filter(Char::isDigit).take(2) }, label = { Text(tr("Day of month (1–28)")) }, singleLine = true,
                    isError = dayInt == null, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                ChipRow(listOf(1, 3, 6, 12), interval, { Schedules.intervalLabel(it) }) { interval = it }
                Text(
                    tr("Skip this for anything your bank already sends an SMS for, or it'll be counted twice."),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(enabled = label.isNotBlank() && parsePaise(amount) != null && dayInt != null, onClick = {
                val sameTiming = initial != null && initial.dayOfMonth == dayInt && initial.intervalMonths == interval
                val next = if (sameTiming) initial!!.nextDate else Schedules.firstDate(LocalDate.now(), dayInt!!).toEpochDay()
                onSave(
                    ScheduledTxn(
                        id = initial?.id ?: 0, label = label.trim(), amountPaise = parsePaise(amount)!!, type = type,
                        category = category, customCategory = custom, paymentMode = mode, dayOfMonth = dayInt!!,
                        intervalMonths = interval, nextDate = next, active = initial?.active ?: true
                    )
                )
            }) { Text(tr("Save")) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Delete")) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        }
    )
}

// ─── IOUs ───────────────────────────────────────────────────────────────────

@Composable
internal fun IouSection(state: SpendUiState, viewModel: SpendViewModel) {
    var adding by remember { mutableStateOf(false) }
    var repaying by remember { mutableStateOf<Iou?>(null) }
    var showSettled by remember { mutableStateOf(false) }
    val summary = remember(state.ious) { IouMath.summarize(state.ious) }
    val today = LocalDate.now().toEpochDay()
    val visible = state.ious.filter { showSettled || !it.isSettled }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            tr("Lent & borrowed"), Icons.Rounded.Handshake,
            subtitle = if (state.ious.isEmpty()) null else tr("Owed to you %1\$s · you owe %2\$s", rupees(summary.owedToYouPaise), rupees(summary.youOwePaise)),
            action = tr("Add") to { adding = true }
        )
        if (state.ious.isEmpty()) EmptyHint(tr("Lent ₹2,000 to a friend? Borrowed from family? Keep track here with a due date."))
        visible.forEach { i ->
            val overdue = !i.isSettled && i.dueDate != null && i.dueDate < today
            PlanCard(onClick = { if (!i.isSettled) repaying = i }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (i.direction == IouDirection.LENT) tr("%1\$s owes you", i.person) else tr("You owe %1\$s", i.person),
                            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            listOfNotNull(
                                i.note,
                                if (i.repaidPaise > 0 && !i.isSettled) tr("%1\$s of %2\$s paid back", rupees(i.repaidPaise), rupees(i.amountPaise)) else null,
                                if (i.isSettled) tr("Settled") else i.dueDate?.let { (if (overdue) tr("Overdue since ") else tr("Due ")) + LocalDate.ofEpochDay(it).format(dayFmt) }
                            ).joinToString(" · ").ifBlank { tr("Since %1\$s", Instant.ofEpochMilli(i.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate().format(dayFmt)) },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        rupees(if (i.isSettled) i.amountPaise else i.outstandingPaise),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                        color = when {
                            i.isSettled -> MaterialTheme.colorScheme.onSurfaceVariant
                            i.direction == IouDirection.LENT -> Color(0xFF2E7D32)
                            else -> MaterialTheme.colorScheme.error
                        }
                    )
                }
            }
        }
        if (state.ious.any { it.isSettled }) {
            TextButton(onClick = { showSettled = !showSettled }) { Text(if (showSettled) tr("Hide settled") else tr("Show settled")) }
        }
    }

    if (adding) IouDialog(onDismiss = { adding = false }, onSave = { viewModel.saveIou(it); adding = false })
    repaying?.let { i ->
        var amount by remember(i.id) { mutableStateOf(paiseText(i.outstandingPaise)) }
        var confirmDelete by remember(i.id) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { repaying = null },
            title = { Text(if (i.direction == IouDirection.LENT) tr("%1\$s paid you back", i.person) else tr("You paid %1\$s back", i.person)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Outstanding: %1\$s", rupees(i.outstandingPaise)))
                    AmountField(amount, { amount = it }, tr("Amount repaid"))
                    if (confirmDelete) Text(tr("Tap Delete again to remove this entry."), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = parsePaise(amount) != null, onClick = { viewModel.repayIou(i, amount); repaying = null }) { Text(tr("Save")) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { if (confirmDelete) { viewModel.deleteIou(i.id); repaying = null } else confirmDelete = true }) { Text(tr("Delete")) }
                    TextButton(onClick = { repaying = null }) { Text(tr("Cancel")) }
                }
            }
        )
    }
}

@Composable
private fun IouDialog(onDismiss: () -> Unit, onSave: (Iou) -> Unit) {
    var person by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf(IouDirection.LENT) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var due by remember { mutableStateOf<LocalDate?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Lent or borrowed")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ChipRow(IouDirection.entries, direction, { if (it == IouDirection.LENT) tr("I lent") else tr("I borrowed") }) { direction = it }
                OutlinedTextField(person, { person = it }, label = { Text(tr("Person")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(amount, { amount = it }, tr("Amount"))
                OutlinedTextField(note, { note = it }, label = { Text(tr("Note (optional)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateButton(due, tr("Due date (optional)")) { due = it }
            }
        },
        confirmButton = {
            TextButton(enabled = person.isNotBlank() && parsePaise(amount) != null, onClick = {
                onSave(Iou(person = person.trim(), direction = direction, amountPaise = parsePaise(amount)!!, note = note.trim().ifBlank { null }, dueDate = due?.toEpochDay()))
            }) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}

// ─── Loans ──────────────────────────────────────────────────────────────────

@Composable
internal fun LoansSection(state: SpendUiState, viewModel: SpendViewModel) {
    var editing by remember { mutableStateOf<Loan?>(null) }
    var adding by remember { mutableStateOf(false) }
    val statuses = remember(state.loans) { state.loans.map { LoanMath.status(it) } }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
            tr("Loans & EMIs"), Icons.Rounded.RequestQuote,
            subtitle = if (statuses.isEmpty()) null else tr("Outstanding %1\$s · EMIs %2\$s/month", rupees(statuses.sumOf { it.outstandingPaise }), rupees(statuses.filter { it.emisLeft > 0 }.sumOf { it.loan.emiPaise })),
            action = tr("Add") to { adding = true }
        )
        if (statuses.isEmpty()) EmptyHint(tr("Add a home, car, personal or card EMI loan to see what's left, EMIs remaining and the payoff date."))
        statuses.forEach { st ->
            PlanCard(onClick = { editing = st.loan }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(st.loan.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (st.emisLeft == 0) tr("Paid off 🎉")
                            else tr("EMI %1\$s · %2\$s left · done by %3\$s", rupees(st.loan.emiPaise), st.emisLeft, st.payoffDate?.format(DateTimeFormatter.ofPattern("MMM yyyy"))),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(rupees(st.outstandingPaise), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(tr("left"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(8.dp))
                val animFill3 = animatedFraction((st.paidFraction).toFloat())
                LinearProgressIndicator(progress = { animFill3 }, modifier = Modifier.fillMaxWidth())
                if (st.emisLeft > 0) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        tr("Next EMI %1\$s · interest still to pay about %2\$s", st.nextEmiDate?.format(dayFmt), rupees(st.interestLeftPaise)),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
    if (adding || editing != null) {
        LoanDialog(
            initial = editing,
            onDismiss = { adding = false; editing = null },
            onSave = { viewModel.saveLoan(it); adding = false; editing = null },
            onDelete = editing?.let { l -> { viewModel.deleteLoan(l.id); editing = null } }
        )
    }
}

@Composable
private fun LoanDialog(initial: Loan?, onDismiss: () -> Unit, onSave: (Loan) -> Unit, onDelete: (() -> Unit)?) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var principal by remember { mutableStateOf(paiseText(initial?.principalPaise)) }
    var rate by remember { mutableStateOf(initial?.let { java.math.BigDecimal(it.annualRateBps).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: "") }
    var tenure by remember { mutableStateOf(initial?.tenureMonths?.toString() ?: "") }
    var first by remember { mutableStateOf(initial?.let { LocalDate.ofEpochDay(it.firstEmiDate) }) }
    var emi by remember { mutableStateOf(paiseText(initial?.emiPaise)) }
    var prepaid by remember { mutableStateOf(paiseText(initial?.prepaidPaise?.takeIf { it > 0 })) }

    val p = parsePaise(principal)
    val bps = rate.trim().toBigDecimalOrNull()?.movePointRight(2)?.toInt()?.takeIf { it in 0..5000 }
    val n = tenure.toIntOrNull()?.takeIf { it in 1..600 }
    val suggested = if (p != null && bps != null && n != null) LoanMath.emi(p, bps, n) else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("Add a loan") else tr("Edit %1\$s", initial.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScrollCompat()) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("Name (e.g. Car loan)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                AmountField(principal, { principal = it }, tr("Loan amount"))
                OutlinedTextField(
                    rate, { rate = it }, label = { Text(tr("Interest rate (% a year, 0 for no-cost EMI)")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                OutlinedTextField(
                    tenure, { tenure = it.filter(Char::isDigit) }, label = { Text(tr("Tenure (months)")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                DateButton(first, tr("First EMI date")) { first = it }
                AmountField(emi, { emi = it }, "EMI")
                if (suggested != null) {
                    TextButton(onClick = { emi = paiseText(suggested) }) { Text(tr("Use calculated EMI %1\$s", rupees(suggested))) }
                }
                AmountField(prepaid, { prepaid = it }, tr("Extra paid towards principal (optional)"))
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank() && p != null && bps != null && n != null && first != null && parsePaise(emi) != null, onClick = {
                onSave(
                    Loan(
                        id = initial?.id ?: 0, name = name.trim(), principalPaise = p!!, annualRateBps = bps!!, tenureMonths = n!!,
                        firstEmiDate = first!!.toEpochDay(), emiPaise = parsePaise(emi)!!, prepaidPaise = parsePaise(prepaid) ?: 0
                    )
                )
            }) { Text(tr("Save")) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Delete")) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
            }
        }
    )
}

// ─── Small shared pieces ────────────────────────────────────────────────────

@Composable
internal fun AmountField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.filter { c -> c.isDigit() || c == '.' }) },
        label = { Text(label) }, prefix = { Text("₹") }, singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { o -> FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) }) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateButton(date: LocalDate?, placeholder: String, onPick: (LocalDate?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(date?.format(dayFmt) ?: placeholder)
    }
    if (open) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = (date ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    onPick(pickerState.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() })
                    open = false
                }) { Text("OK") }
            },
            dismissButton = {
                Row {
                    if (date != null) TextButton(onClick = { onPick(null); open = false }) { Text(tr("Clear")) }
                    TextButton(onClick = { open = false }) { Text(tr("Cancel")) }
                }
            }
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun Modifier.verticalScrollCompat(): Modifier = this.verticalScroll(rememberScrollState())
