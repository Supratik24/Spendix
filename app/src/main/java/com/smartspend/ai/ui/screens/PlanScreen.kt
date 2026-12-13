package com.smartspend.ai.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.CardBill
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Goal
import com.smartspend.ai.domain.*
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.formatShortDate
import com.smartspend.ai.ui.components.getCategoryIcon
import com.smartspend.ai.ui.components.label
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.viewmodel.SpendViewModel
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

private val OkGreen = Color(0xFF4CAF50)
private val WarnAmber = Color(0xFFFFA000)
private val OverRed = Color(0xFFE53935)
private const val DAY = 86_400_000L

@Composable
fun PlanScreen(state: SpendUiState, viewModel: SpendViewModel, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis()
    val month = YearMonth.now()
    val budgetStatuses = remember(state.budgets, state.transactions) { BudgetMath.statuses(state.budgets, state.transactions, month) }
    val recurring = remember(state.transactions) { RecurringDetector.detect(state.transactions, now) }
    val accounts = remember(state.transactions) { AccountsAnalyzer.summarize(state.transactions) }
    val openBills = state.cardBills.filter { !it.isPaid && it.dueDate >= now - 7 * DAY }.sortedBy { it.dueDate }
    val upcomingRecurring = recurring.filter { it.nextExpectedAt in (now - DAY)..(now + 30 * DAY) }

    var budgetDialogFor by remember { mutableStateOf<Category?>(null) }
    var showNewBudget by remember { mutableStateOf(false) }
    var showNewGoal by remember { mutableStateOf(false) }
    var addMoneyGoal by remember { mutableStateOf<Goal?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── Budgets ────────────────────────────────────────────────────────
        item {
            SectionHeader("Budgets · ${month.month.name.lowercase().replaceFirstChar { it.uppercase() }}", Icons.Rounded.Savings,
                action = "Add" to { showNewBudget = true })
        }
        if (budgetStatuses.isEmpty()) {
            item { EmptyHint("Set a monthly limit for a category (like Food ₹5,000). You'll get a notification at 80% and 100%.") }
        }
        items(budgetStatuses, key = { "b_${it.category}" }) { s ->
            BudgetRow(s, onClick = { budgetDialogFor = s.category })
        }

        // ── Upcoming bills ─────────────────────────────────────────────────
        item { SectionHeader("Upcoming bills", Icons.Rounded.EventNote) }
        if (openBills.isEmpty() && upcomingRecurring.isEmpty()) {
            item { EmptyHint("Credit card statements and repeating payments (rent, EMIs, subscriptions) found in your SMS will show up here with reminders.") }
        }
        items(openBills, key = { "cb_${it.id}" }) { bill ->
            CardBillRow(bill, now, onPaid = { viewModel.setCardBillPaid(bill.id, true) }, onDelete = { viewModel.deleteCardBill(bill.id) })
        }
        items(upcomingRecurring, key = { "ur_${it.merchant}" }) { r -> RecurringRow(r, now, upcoming = true) }

        // ── Subscriptions ──────────────────────────────────────────────────
        if (recurring.isNotEmpty()) {
            item {
                val monthlyCost = recurring.sumOf { r -> r.typicalAmountPaise * 30 / r.intervalDays.coerceAtLeast(1) }
                SectionHeader("Subscriptions & repeating payments", Icons.Rounded.Autorenew,
                    subtitle = "About ₹${formatMoney(monthlyCost)} a month in total")
            }
            items(recurring, key = { "r_${it.merchant}" }) { r -> RecurringRow(r, now, upcoming = false) }
        }

        // ── Goals ──────────────────────────────────────────────────────────
        item { SectionHeader("Savings goals", Icons.Rounded.Flag, action = "New" to { showNewGoal = true }) }
        if (state.goals.isEmpty()) {
            item { EmptyHint("Saving for something? Add a goal like \"Goa trip ₹30,000 by March\" and track it here.") }
        }
        items(state.goals, key = { "g_${it.id}" }) { goal ->
            GoalRow(goal, onAdd = { addMoneyGoal = goal }, onDelete = { viewModel.deleteGoal(goal.id) })
        }

        // ── Accounts ───────────────────────────────────────────────────────
        item {
            SectionHeader("Accounts", Icons.Rounded.AccountBalance,
                subtitle = "Grouped from bank SMS. Balance is the latest one your bank reported.")
        }
        if (accounts.isEmpty()) item { EmptyHint("Import SMS to see your bank accounts and cards.") }
        items(accounts, key = { it.key }) { a -> AccountRow(a) }
    }

    // ── Dialogs ────────────────────────────────────────────────────────────
    if (showNewBudget || budgetDialogFor != null) {
        val existing = state.budgets.firstOrNull { it.category == budgetDialogFor }
        BudgetDialog(
            initialCategory = budgetDialogFor,
            initialAmount = existing?.let { (it.limitPaise / 100).toString() } ?: "",
            usedCategories = state.budgets.map { it.category }.toSet(),
            onDismiss = { showNewBudget = false; budgetDialogFor = null },
            onSave = { cat, amt -> viewModel.setBudget(cat, amt); showNewBudget = false; budgetDialogFor = null },
            onDelete = budgetDialogFor?.let { c -> { viewModel.removeBudget(c); budgetDialogFor = null } }
        )
    }
    if (showNewGoal) {
        GoalDialog(onDismiss = { showNewGoal = false }, onSave = { viewModel.saveGoal(it); showNewGoal = false })
    }
    addMoneyGoal?.let { goal ->
        AmountDialog(
            title = "Update \"${goal.name}\"",
            hint = "Amount to add (use − to withdraw)",
            onDismiss = { addMoneyGoal = null },
            onSave = { viewModel.addToGoal(goal, it); addMoneyGoal = null }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    subtitle: String? = null,
    action: Pair<String, () -> Unit>? = null
) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (action != null) {
            TextButton(onClick = action.second) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(action.first)
            }
        }
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            .padding(14.dp)
    )
}

@Composable
private fun PlanCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) { Column(Modifier.padding(14.dp), content = content) }
}

@Composable
private fun BudgetRow(s: BudgetStatus, onClick: () -> Unit) {
    val color = when {
        s.fraction >= 1f -> OverRed
        s.fraction >= 0.8f -> WarnAmber
        else -> OkGreen
    }
    PlanCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(getCategoryIcon(s.category), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(s.category.label(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text("₹${formatMoney(s.spentPaise)} / ₹${formatMoney(s.limitPaise)}", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { s.fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = color.copy(alpha = 0.15f)
        )
        Spacer(Modifier.height(6.dp))
        val daysLeft = YearMonth.now().lengthOfMonth() - LocalDate.now().dayOfMonth + 1
        Text(
            if (s.remainingPaise >= 0) "₹${formatMoney(s.remainingPaise)} left · about ₹${formatMoney(s.remainingPaise / daysLeft)} a day for $daysLeft days"
            else "Over by ₹${formatMoney(-s.remainingPaise)}",
            style = MaterialTheme.typography.bodySmall,
            color = if (s.remainingPaise >= 0) MaterialTheme.colorScheme.onSurfaceVariant else OverRed
        )
    }
}

@Composable
private fun CardBillRow(bill: CardBill, now: Long, onPaid: () -> Unit, onDelete: () -> Unit) {
    val days = Math.floorDiv(bill.dueDate - now, DAY).toInt()
    val color = when { days < 0 -> OverRed; days <= 3 -> WarnAmber; else -> MaterialTheme.colorScheme.primary }
    PlanCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CreditCard, contentDescription = null, tint = color)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(bill.cardLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        days < 0 -> "Overdue since ${formatShortDate(bill.dueDate)}"
                        days == 0 -> "Due today"
                        else -> "Due ${formatShortDate(bill.dueDate)} · in $days day${if (days > 1) "s" else ""}"
                    },
                    style = MaterialTheme.typography.bodySmall, color = color
                )
                bill.minDuePaise?.let { Text("Minimum due ₹${formatMoney(it)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text("₹${formatMoney(bill.amountDuePaise)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDelete) { Text("Dismiss") }
            TextButton(onClick = onPaid) { Text("Mark paid") }
        }
    }
}

@Composable
private fun RecurringRow(r: RecurringPayment, now: Long, upcoming: Boolean) {
    PlanCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (upcoming) Icons.Rounded.Schedule else getCategoryIcon(r.category), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(r.merchant, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val days = Math.floorDiv(r.nextExpectedAt - now, DAY).toInt()
                Text(
                    if (upcoming) (if (days <= 0) "Expected today" else "Expected ${formatShortDate(r.nextExpectedAt)} · in $days day${if (days > 1) "s" else ""}")
                    else "${r.frequencyLabel} · last paid ${formatShortDate(r.lastPaidAt)} · ${r.occurrences} payments",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("~₹${formatMoney(r.typicalAmountPaise)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun GoalRow(goal: Goal, onAdd: () -> Unit, onDelete: () -> Unit) {
    val fraction = if (goal.targetPaise > 0) goal.savedPaise.toFloat() / goal.targetPaise else 0f
    var confirmDelete by remember { mutableStateOf(false) }
    PlanCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Text(goal.name.take(1).uppercase(), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(goal.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "₹${formatMoney(goal.savedPaise)} of ₹${formatMoney(goal.targetPaise)}" +
                        (goal.deadline?.let { " · by ${formatShortDate(it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("${(fraction * 100).toInt().coerceAtMost(999)}%", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = if (fraction >= 1f) OkGreen else MaterialTheme.colorScheme.primary
        )
        val monthly = GoalMath.monthlyNeeded(goal.targetPaise, goal.savedPaise, goal.deadline)
        if (fraction >= 1f) {
            Spacer(Modifier.height(6.dp)); Text("Goal reached 🎉", style = MaterialTheme.typography.bodySmall, color = OkGreen)
        } else if (monthly != null) {
            Spacer(Modifier.height(6.dp))
            Text("Save about ₹${formatMoney(monthly)} a month to get there on time", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
            TextButton(onClick = onAdd) { Text("Add money") }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete goal?") },
            text = { Text("\"${goal.name}\" and its progress will be removed.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun AccountRow(a: AccountSummary) {
    PlanCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (a.isCard) Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(a.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    "${a.txnCount} transactions · out ₹${formatMoney(a.spentPaise)} · in ₹${formatMoney(a.receivedPaise)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (a.balancePaise != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("₹${formatMoney(a.balancePaise)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    a.balanceAt?.let { Text("as of ${formatShortDate(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

// ─── Dialogs ────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetDialog(
    initialCategory: Category?,
    initialAmount: String,
    usedCategories: Set<Category>,
    onDismiss: () -> Unit,
    onSave: (Category, String) -> Unit,
    onDelete: (() -> Unit)?
) {
    val choices = Category.entries.filter { it != Category.INCOME && it != Category.REFUND && (it == initialCategory || it !in usedCategories) }
    var category by remember { mutableStateOf(initialCategory ?: choices.firstOrNull() ?: Category.FOOD) }
    var amount by remember { mutableStateOf(initialAmount) }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialCategory == null) "New budget" else "Edit budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (initialCategory == null) expanded = !expanded }) {
                    OutlinedTextField(
                        value = category.label(), onValueChange = {}, readOnly = true, label = { Text("Category") },
                        trailingIcon = { if (initialCategory == null) ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        choices.forEach { c -> DropdownMenuItem(text = { Text(c.label()) }, onClick = { category = c; expanded = false }) }
                    }
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it }, singleLine = true,
                    label = { Text("Monthly limit (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(category, amount) }, enabled = amount.replace(",", "").toBigDecimalOrNull()?.signum() == 1) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}

@Composable
private fun GoalDialog(onDismiss: () -> Unit, onSave: (Goal) -> Unit) {
    var name by remember { mutableStateOf("") }
    var target by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    var months by remember { mutableStateOf("") }
    val targetPaise = target.replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New savings goal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("What for? (e.g. Goa trip)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(target, { target = it }, label = { Text("Target amount (₹)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(saved, { saved = it }, label = { Text("Already saved (₹, optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(months, { months = it.filter(Char::isDigit) }, label = { Text("In how many months? (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && (targetPaise ?: 0) > 0,
                onClick = {
                    val deadline = months.toIntOrNull()?.takeIf { it > 0 }?.let {
                        LocalDate.now().plusMonths(it.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    }
                    onSave(Goal(
                        name = name.trim(), targetPaise = targetPaise!!,
                        savedPaise = saved.replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: 0L,
                        deadline = deadline
                    ))
                }
            ) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AmountDialog(title: String, hint: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var amount by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(amount, { amount = it }, label = { Text(hint) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text), modifier = Modifier.fillMaxWidth())
        },
        confirmButton = { TextButton(onClick = { onSave(amount.replace("−", "-")) }, enabled = amount.replace("−", "-").replace(",", "").toBigDecimalOrNull() != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
