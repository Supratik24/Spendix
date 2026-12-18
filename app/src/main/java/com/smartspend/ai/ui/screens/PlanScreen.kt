package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.animatedFraction

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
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
    val month = BillingCycle.current()
    val budgetStatuses = remember(state.budgets, state.transactions) { BudgetMath.statuses(state.budgets, state.transactions, month) }
    val recurring = remember(state.transactions) { RecurringDetector.detect(state.transactions, now) }
    val accounts = remember(state.transactions) { AccountsAnalyzer.summarize(state.transactions) }
    val openBills = state.cardBills.filter { !it.isPaid && it.dueDate >= now - 7 * DAY }.sortedBy { it.dueDate }
    val upcomingRecurring = recurring.filter { it.nextExpectedAt in (now - DAY)..(now + 30 * DAY) }

    var budgetDialogFor by remember { mutableStateOf<Category?>(null) }
    var showNewBudget by remember { mutableStateOf(false) }
    var showNewGoal by remember { mutableStateOf(false) }
    var addMoneyGoal by remember { mutableStateOf<Goal?>(null) }
    var nicknameTarget by remember { mutableStateOf<AccountSummary?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── Net worth ──────────────────────────────────────────────────────
        item { NetWorthSection(state, viewModel) }

        // ── Budgets ────────────────────────────────────────────────────────
        item {
            SectionHeader(tr("Budgets · %1\$s", BillingCycle.label(month, "MMMM")), Icons.Rounded.Savings,
                action = tr("Add") to { showNewBudget = true })
        }
        item { OverallBudgetCard(state, viewModel) }
        if (budgetStatuses.isEmpty()) {
            item { EmptyHint(tr("Set a monthly limit for a category (like Food ₹5,000). You'll get a notification at 80% and 100%.")) }
        }
        items(budgetStatuses, key = { "b_${it.category}" }) { s ->
            BudgetRow(s, onClick = { budgetDialogFor = s.category })
        }

        // ── Upcoming bills ─────────────────────────────────────────────────
        item { SectionHeader(tr("Upcoming bills"), Icons.AutoMirrored.Rounded.EventNote) }
        if (openBills.isEmpty() && upcomingRecurring.isEmpty()) {
            item { EmptyHint(tr("Credit card statements and repeating payments (rent, EMIs, subscriptions) found in your SMS will show up here with reminders.")) }
        }
        items(openBills, key = { "cb_${it.id}" }) { bill ->
            CardBillRow(bill, now, onPaid = { viewModel.setCardBillPaid(bill.id, true) }, onDelete = { viewModel.deleteCardBill(bill.id) })
        }
        items(upcomingRecurring, key = { "ur_${it.merchant}" }) { r -> RecurringRow(r, now, upcoming = true) }

        // ── Scheduled entries ──────────────────────────────────────────────
        item { ScheduledSection(state, viewModel) }

        // ── Subscriptions ──────────────────────────────────────────────────
        if (recurring.isNotEmpty()) {
            item {
                val monthlyCost = recurring.sumOf { r -> r.typicalAmountPaise * 30 / r.intervalDays.coerceAtLeast(1) }
                SectionHeader(tr("Subscriptions & repeating payments"), Icons.Rounded.Autorenew,
                    subtitle = tr("About ₹%1\$s a month in total", formatMoney(monthlyCost)),
                    action = tr("Manage") to { viewModel.openPage(com.smartspend.ai.ui.model.Page.Subscriptions) })
            }
            items(recurring, key = { "r_${it.merchant}" }) { r -> RecurringRow(r, now, upcoming = false) }
        }

        // ── Lent & borrowed, loans ─────────────────────────────────────────
        item { IouSection(state, viewModel) }
        item { LoansSection(state, viewModel) }

        // ── Goals ──────────────────────────────────────────────────────────
        item { SectionHeader(tr("Savings goals"), Icons.Rounded.Flag, action = tr("New") to { showNewGoal = true }) }
        if (state.goals.isEmpty()) {
            item { EmptyHint(tr("Saving for something? Add a goal like \"Goa trip ₹30,000 by March\" and track it here.")) }
        }
        items(state.goals, key = { "g_${it.id}" }) { goal ->
            GoalRow(goal, onAdd = { addMoneyGoal = goal }, onDelete = { viewModel.deleteGoal(goal.id) })
        }

        // ── Cash wallet ────────────────────────────────────────────────────
        item { SectionHeader(tr("Cash wallet"), Icons.Rounded.Payments) }
        item { CashWalletCard(state) }

        // ── Accounts ───────────────────────────────────────────────────────
        item {
            SectionHeader(tr("Accounts"), Icons.Rounded.AccountBalance,
                subtitle = tr("Grouped from bank SMS. Balance is the latest one your bank reported."))
        }
        if (accounts.isEmpty()) item { EmptyHint(tr("Import SMS to see your bank accounts and cards.")) }
        items(accounts, key = { it.key }) { a ->
            AccountRow(
                a = a,
                displayName = com.smartspend.ai.domain.AccountNicknames.display(a, state.accountNicknames),
                hasNickname = a.key in state.accountNicknames,
                onClick = { nicknameTarget = a }
            )
        }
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
            title = tr("Update \"%1\$s\"", goal.name),
            hint = tr("Amount to add (use − to withdraw)"),
            onDismiss = { addMoneyGoal = null },
            onSave = { viewModel.addToGoal(goal, it); addMoneyGoal = null }
        )
    }
    nicknameTarget?.let { acc ->
        var nick by remember(acc.key) { mutableStateOf(state.accountNicknames[acc.key] ?: "") }
        AlertDialog(
            onDismissRequest = { nicknameTarget = null },
            title = { Text(tr("Name account")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(acc.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = nick,
                        onValueChange = { nick = it },
                        label = { Text(tr("Nickname (blank to reset)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setAccountNickname(acc.key, nick)
                    nicknameTarget = null
                }) { Text(tr("Save")) }
            },
            dismissButton = {
                TextButton(onClick = { nicknameTarget = null }) { Text(tr("Cancel")) }
            }
        )
    }
}

@Composable
internal fun SectionHeader(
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
internal fun EmptyHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(14.dp)
    )
}

@Composable
internal fun PlanCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        modifier = Modifier.appear().fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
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
            Text(tr("₹%1\$s / ₹%2\$s", formatMoney(s.spentPaise), formatMoney(s.limitPaise)), style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(8.dp))
        val animFill0 = animatedFraction((s.fraction.coerceIn(0f, 1f)).toFloat())
        LinearProgressIndicator(
            progress = { animFill0 },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = color.copy(alpha = 0.15f)
        )
        Spacer(Modifier.height(6.dp))
        val daysLeft = BillingCycle.daysLeft()
        Text(
            if (s.remainingPaise >= 0) tr("₹%1\$s left · about ₹%2\$s a day for %3\$s days", formatMoney(s.remainingPaise), formatMoney(s.remainingPaise / daysLeft), daysLeft)
            else tr("Over by ₹%1\$s", formatMoney(-s.remainingPaise)),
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
                        days < 0 -> tr("Overdue since %1\$s", formatShortDate(bill.dueDate))
                        days == 0 -> tr("Due today")
                        else -> tr("Due %1\$s · in %2\$s day%3\$s", formatShortDate(bill.dueDate), days, if (days > 1) "s" else "")
                    },
                    style = MaterialTheme.typography.bodySmall, color = color
                )
                bill.minDuePaise?.let { Text(tr("Minimum due ₹%1\$s", formatMoney(it)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Text("₹${formatMoney(bill.amountDuePaise)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDelete) { Text(tr("Dismiss")) }
            TextButton(onClick = onPaid) { Text(tr("Mark paid")) }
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
                    if (upcoming) (if (days <= 0) tr("Expected today") else tr("Expected %1\$s · in %2\$s day%3\$s", formatShortDate(r.nextExpectedAt), days, if (days > 1) "s" else ""))
                    else tr("%1\$s · last paid %2\$s · %3\$s payments", r.frequencyLabel, formatShortDate(r.lastPaidAt), r.occurrences),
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
                    tr("₹%1\$s of ₹%2\$s", formatMoney(goal.savedPaise), formatMoney(goal.targetPaise)) +
                        (goal.deadline?.let { tr(" · by %1\$s", formatShortDate(it)) } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("${(fraction * 100).toInt().coerceAtMost(999)}%", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(8.dp))
        val animFill1 = animatedFraction((fraction.coerceIn(0f, 1f)).toFloat())
        LinearProgressIndicator(
            progress = { animFill1 },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
            color = if (fraction >= 1f) OkGreen else MaterialTheme.colorScheme.primary
        )
        val monthly = GoalMath.monthlyNeeded(goal.targetPaise, goal.savedPaise, goal.deadline)
        if (fraction >= 1f) {
            Spacer(Modifier.height(6.dp)); Text(tr("Goal reached 🎉"), style = MaterialTheme.typography.bodySmall, color = OkGreen)
        } else if (monthly != null) {
            Spacer(Modifier.height(6.dp))
            Text(tr("Save about ₹%1\$s a month to get there on time", formatMoney(monthly)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { confirmDelete = true }) { Text(tr("Delete")) }
            TextButton(onClick = onAdd) { Text(tr("Add money")) }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(tr("Delete goal?")) },
            text = { Text(tr("\"%1\$s\" and its progress will be removed.", goal.name)) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text(tr("Delete")) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(tr("Cancel")) } }
        )
    }
}

@Composable
private fun AccountRow(
    a: AccountSummary,
    displayName: String = a.label,
    hasNickname: Boolean = false,
    onClick: () -> Unit = {}
) {
    PlanCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (a.isCard) Icons.Rounded.CreditCard else Icons.Rounded.AccountBalance, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (hasNickname) {
                    Text(a.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(
                    tr("%1\$s transactions · out ₹%2\$s · in ₹%3\$s", a.txnCount, formatMoney(a.spentPaise), formatMoney(a.receivedPaise)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (a.balancePaise != null) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("₹${formatMoney(a.balancePaise)}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    a.balanceAt?.let { Text(tr("as of %1\$s", formatShortDate(it)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

/**
 * Cash in hand = ATM withdrawals + cash received − cash spent, plus a correction the user
 * can set when the app's number doesn't match what's in their wallet.
 */
@Composable
private fun CashWalletCard(state: SpendUiState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE) }
    var adjustPaise by remember { mutableStateOf(prefs.getLong("cash_adjust_paise", 0L)) }
    var showAdjust by remember { mutableStateOf(false) }
    val all = remember(state.transactions) { CashWallet.summarize(state.transactions) }
    val cycle = BillingCycle.current()
    val thisCycle = remember(state.transactions) { CashWallet.summarize(state.transactions.filter { it.yearMonth() == cycle }) }
    val balance = all.balancePaise + adjustPaise

    PlanCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("Cash in hand"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    (if (balance < 0) "−₹" else "₹") + formatMoney(kotlin.math.abs(balance)),
                    style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold
                )
            }
            TextButton(onClick = { showAdjust = true }) { Text(tr("Adjust")) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            tr("This month: withdrew ₹%1\$s · spent ₹%2\$s in cash", formatMoney(thisCycle.withdrawnPaise), formatMoney(thisCycle.spentPaise)),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            tr("ATM withdrawals aren't counted as spending. Add cash expenses with \"Paid with: Cash\" so they come out of this wallet."),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (balance < 0) {
            Text(
                tr("Negative balance usually means cash you had before using Spendix. Tap Adjust to set the real amount."),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error
            )
        }
    }

    if (showAdjust) {
        var text by remember { mutableStateOf((balance.coerceAtLeast(0) / 100).toString()) }
        AlertDialog(
            onDismissRequest = { showAdjust = false },
            title = { Text(tr("Cash in your wallet now")) },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.filter(Char::isDigit) },
                    prefix = { Text("₹") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    text.toLongOrNull()?.let { actual ->
                        adjustPaise = actual * 100 - all.balancePaise
                        prefs.edit().putLong("cash_adjust_paise", adjustPaise).apply()
                    }
                    showAdjust = false
                }) { Text(tr("Save")) }
            },
            dismissButton = { TextButton(onClick = { showAdjust = false }) { Text(tr("Cancel")) } }
        )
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
        title = { Text(if (initialCategory == null) tr("New budget") else tr("Edit budget")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { if (initialCategory == null) expanded = !expanded }) {
                    OutlinedTextField(
                        value = category.label(), onValueChange = {}, readOnly = true, label = { Text(tr("Category")) },
                        trailingIcon = { if (initialCategory == null) ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        choices.forEach { c -> DropdownMenuItem(text = { Text(c.label()) }, onClick = { category = c; expanded = false }) }
                    }
                }
                OutlinedTextField(
                    value = amount, onValueChange = { amount = it }, singleLine = true,
                    label = { Text(tr("Monthly limit (₹)")) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(category, amount) }, enabled = amount.replace(",", "").toBigDecimalOrNull()?.signum() == 1) { Text(tr("Save")) }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(tr("Cancel")) }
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
        title = { Text(tr("New savings goal")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(tr("What for? (e.g. Goa trip)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(target, { target = it }, label = { Text(tr("Target amount (₹)")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(saved, { saved = it }, label = { Text(tr("Already saved (₹, optional)")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(months, { months = it.filter(Char::isDigit) }, label = { Text(tr("In how many months? (optional)")) }, singleLine = true,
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
            ) { Text(tr("Create")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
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
        confirmButton = { TextButton(onClick = { onSave(amount.replace("−", "-")) }, enabled = amount.replace("−", "-").replace(",", "").toBigDecimalOrNull() != null) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}
