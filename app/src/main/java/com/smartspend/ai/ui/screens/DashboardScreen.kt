package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.filled.People
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.ui.components.*
import com.smartspend.ai.ui.dialogs.ManualTransactionDialog
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.viewmodel.SpendViewModel
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    state: SpendUiState,
    viewModel: SpendViewModel,
    onRequestSmsPermission: () -> Unit,
    userName: String?,
    onOpenAccount: () -> Unit,
    openAddRequest: Boolean = false,
    onAddRequestHandled: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showManualEntryDialog by remember { mutableStateOf(false) }
    LaunchedEffect(openAddRequest) {
        if (openAddRequest) { showManualEntryDialog = true; onAddRequestHandled() }
    }
    val now = remember { System.currentTimeMillis() }
    val budgetAlerts = remember(state.budgets, state.transactions) {
        com.smartspend.ai.domain.BudgetMath.statuses(state.budgets, state.transactions, com.smartspend.ai.domain.BillingCycle.current()).filter { it.fraction >= 0.8f }
    }
    val dueSoon = state.cardBills.filter { !it.isPaid && it.dueDate in (now - 86_400_000L * 7)..(now + 86_400_000L * 5) }

    val monthLabel = state.selectedMonth?.let { com.smartspend.ai.domain.BillingCycle.label(it, "MMMM") } ?: tr("All Time")
    val isFiltered = state.searchQuery.isNotBlank() || state.selectedCategory != null || state.highlightedCategory != null ||
        state.advancedFilter.activeCount > 0
    var showFilterSheet by remember { mutableStateOf(false) }
    var calendarMode by rememberSaveable { mutableStateOf(false) }
    val cycle = state.selectedMonth ?: com.smartspend.ai.domain.BillingCycle.current()
    var selectedDayEpoch by rememberSaveable(cycle.toString()) {
        mutableStateOf(
            java.time.LocalDate.now().takeIf { com.smartspend.ai.domain.BillingCycle.cycleOf(it) == cycle }?.toEpochDay()
        )
    }
    val selectedDay = selectedDayEpoch?.let { java.time.LocalDate.ofEpochDay(it) }
    val zone = remember { java.time.ZoneId.systemDefault() }
    val listTransactions = if (calendarMode && !state.advancedFilter.hasDateRange) {
        state.filteredTransactions.filter { t ->
            selectedDay != null && java.time.Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate() == selectedDay
        }
    } else state.filteredTransactions
    androidx.activity.compose.BackHandler(enabled = state.isSelecting) { viewModel.clearSelection() }

    val context = androidx.compose.ui.platform.LocalContext.current
    val hasSmsPermission = androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED

    Scaffold(
        modifier = modifier,
        topBar = {
            if (state.isSelecting) {
                BulkActionBar(
                    count = state.selectedIds.size,
                    onClose = viewModel::clearSelection,
                    onSelectAll = { viewModel.selectAll(state.filteredTransactions.map { it.id }) },
                    onSetCategory = { c, custom -> viewModel.bulkSetCategory(c, custom) },
                    onAddTag = { viewModel.bulkAddTag(it) },
                    onMarkTransfer = { viewModel.bulkSetTransfer(it) },
                    onDelete = { viewModel.bulkDelete() }
                )
            } else {
                Header(
                    userName = userName,
                    onOpenAccount = onOpenAccount
                )
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Month navigation & All Time carousel
            item {
                MonthSelector(
                    selectedMonth = state.selectedMonth,
                    onPreviousMonth = viewModel::selectPreviousMonth,
                    onNextMonth = viewModel::selectNextMonth,
                    onCurrentMonth = viewModel::selectCurrentMonth,
                    onAllTime = viewModel::selectAllTime
                )
            }

            if (!state.loaded) {
                item { ShimmerList() }
                return@LazyColumn
            }

            if (state.hasSampleData) {
                item { SampleDataBanner(onRemove = viewModel::removeSampleData) }
            }

            // Month balance overview
            item {
                BalanceCard(
                    balancePaise = state.balancePaise,
                    spentPaise = state.spentPaise,
                    earnedPaise = state.earnedPaise,
                    monthLabel = monthLabel
                )
            }

            // What can still be spent today
            item {
                SafeToSpendCard(
                    state = state,
                    onOpenChallenges = { viewModel.openPage(com.smartspend.ai.ui.model.Page.Challenges) },
                    onSetBudget = { viewModel.setTab(com.smartspend.ai.ui.model.MainTab.PLAN) }
                )
            }

            // Budget warnings & bills due soon (details live in the Plan tab)
            if (budgetAlerts.isNotEmpty() || dueSoon.isNotEmpty()) {
                item {
                    Card( modifier = Modifier.appear().pressScale(),border = com.smartspend.ai.ui.theme.glassBorder(), 
                        onClick = { viewModel.setTab(com.smartspend.ai.ui.model.MainTab.PLAN) },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            budgetAlerts.forEach { b ->
                                Text(
                                    if (b.fraction >= 1f) tr("⚠️ %1\$s budget exceeded by ₹%2\$s", b.category.label(), formatMoney(-b.remainingPaise))
                                    else tr("⚠️ %1\$s budget %2\$s%% used", b.category.label(), (b.fraction * 100).toInt()),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            dueSoon.forEach { bill ->
                                Text(tr("💳 %1\$s: ₹%2\$s due %3\$s", bill.cardLabel, formatMoney(bill.amountDuePaise), formatShortDate(bill.dueDate)), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            // SMS Import status card
            if (!hasSmsPermission || state.importStatus is com.smartspend.ai.ui.model.ImportStatus.Importing) {
                item {
                    ImportCard(
                        status = state.importStatus,
                        onEnable = onRequestSmsPermission
                    )
                }
            }

            // Category Donut Breakdown & Insight
            if (state.expenses.isNotEmpty()) {
                item {
                    SpendingBreakdown(
                        spendingByCategory = state.spendingByCategory,
                        totalSpentPaise = state.totalCategorizedSpend,
                        highlightedCategory = state.highlightedCategory,
                        onCategoryClick = viewModel::setHighlightedCategory,
                        onClearHighlight = { viewModel.setHighlightedCategory(null) }
                    )
                }
                item {
                    InsightCard(spendingByCategory = state.spendingByCategory)
                }
            }

            // Search and Category filter
            item {
                SearchAndFilterBar(
                    searchQuery = state.searchQuery,
                    onSearchQueryChange = viewModel::setSearchQuery,
                    selectedCategory = state.selectedCategory,
                    onCategorySelected = viewModel::setSelectedCategory,
                    activeFilterCount = state.advancedFilter.activeCount,
                    onOpenFilters = { showFilterSheet = true }
                )
            }

            state.smartFilter?.let { f -> item { SmartSearchSummary(f) } }

            if (state.advancedFilter.activeCount > 0) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            state.advancedFilter.describe(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = viewModel::clearAdvancedFilter) { Text(tr("Clear")) }
                    }
                }
            }



            // Activity list header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            calendarMode && selectedDay != null -> selectedDay.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.getDefault()))
                            calendarMode -> tr("Pick a day")
                            isFiltered -> tr("Matching Transactions")
                            else -> tr("Activity in %1\$s", monthLabel)
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (state.isSelecting) tr("Long-press to select") else "${listTransactions.size} total",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    IconButton(onClick = { calendarMode = !calendarMode }) {
                        Icon(
                            if (calendarMode) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.CalendarMonth,
                            contentDescription = if (calendarMode) tr("Show list") else tr("Show calendar"),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (calendarMode && !state.advancedFilter.hasDateRange) {
                item {
                    SpendCalendar(
                        transactions = state.filteredTransactions,
                        cycle = cycle,
                        selectedDay = selectedDay,
                        onSelectDay = { selectedDayEpoch = it.toEpochDay() }
                    )
                }
            }

            item {
                QuickAddRow(
                    templates = state.templates,
                    onUse = { t ->
                        viewModel.useTemplate(t)
                        android.widget.Toast.makeText(context, tr("Added %1\$s", t.chipText()), android.widget.Toast.LENGTH_SHORT).show()
                    },
                    onSave = { viewModel.saveTemplate(it) },
                    onDelete = { viewModel.deleteTemplate(it) }
                )
            }

            // List or Empty state
            if (listTransactions.isEmpty()) {
                item {
                    EmptyTransactions(isFiltered = isFiltered)
                }
                if (state.transactions.isEmpty()) {
                    item { TrySampleDataButton(onClick = viewModel::loadSampleData) }
                }
            } else {
                items(listTransactions, key = Transaction::id) { transaction ->
                    Box(modifier = Modifier.animateItem()) {
                        TransactionRow(
                            transaction = transaction,
                            selected = transaction.id in state.selectedIds,
                            onClick = {
                                if (state.isSelecting) viewModel.toggleSelected(transaction.id)
                                else viewModel.selectTransaction(transaction)
                            },
                            onLongClick = { viewModel.toggleSelected(transaction.id) }
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    if (showFilterSheet) {
        FilterSheet(
            current = state.advancedFilter,
            transactions = state.transactions,
            onApply = { viewModel.setAdvancedFilter(it); showFilterSheet = false },
            onDismiss = { showFilterSheet = false }
        )
    }
    if (showManualEntryDialog) {
        ManualTransactionDialog(
            onDismiss = { showManualEntryDialog = false },
            lastFxRate = viewModel::lastFxRate,
            onSave = { entry ->
                viewModel.addManual(
                    entry.amount, entry.type, entry.category, entry.merchant, entry.customCategory,
                    currency = entry.currency, inrPerUnit = entry.inrPerUnit, occurredAt = entry.occurredAt,
                    paymentMode = entry.paymentMode
                )
                if (entry.saveAsTemplate && entry.currency == "INR") {
                    entry.amount.trim().replace(",", "").toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.let { paise ->
                        viewModel.saveTemplate(
                            com.smartspend.ai.data.QuickTemplate(
                                label = entry.merchant.ifBlank { entry.customCategory ?: entry.category.label() }.take(20),
                                amountPaise = paise, type = entry.type, category = entry.category,
                                customCategory = entry.customCategory, paymentMode = entry.paymentMode
                            )
                        )
                    }
                }
                showManualEntryDialog = false
            }
        )
    }
}
