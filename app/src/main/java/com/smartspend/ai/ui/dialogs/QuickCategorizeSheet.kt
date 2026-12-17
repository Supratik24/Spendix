package com.smartspend.ai.ui.dialogs

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.domain.SmartCategorizer
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.formatShortDate
import com.smartspend.ai.ui.components.getCategoryIcon
import com.smartspend.ai.ui.components.label
import com.smartspend.ai.ui.theme.getCategoryBgColor
import com.smartspend.ai.ui.theme.getCategoryColor

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickCategorizeSheet(
    queue: List<Transaction>,
    allTransactions: List<Transaction>,
    queueMode: Boolean,
    onCategorize: (Transaction, Category, String?, TransactionType) -> Unit,
    onMarkTransfer: (Transaction, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE) }
    val customSpendNames = remember { SmartCategorizer.parseCustomCategoryNames(prefs.getString("custom_spend_categories", "")) }
    val customCreditNames = remember { SmartCategorizer.parseCustomCategoryNames(prefs.getString("custom_credit_categories", "")) }

    var skippedIds by remember { mutableStateOf(emptySet<Long>()) }
    val activeQueue = remember(queue, skippedIds) { queue.filter { it.id !in skippedIds } }

    LaunchedEffect(queueMode, activeQueue.size, skippedIds.size) {
        if (queueMode && activeQueue.isEmpty() && skippedIds.isEmpty()) {
            onDismiss()
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        val current = activeQueue.firstOrNull()
        if (current == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                Text(tr("All caught up!"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (skippedIds.isNotEmpty()) {
                    TextButton(onClick = { skippedIds = emptySet() }) {
                        Text(tr("Review skipped (%1\$s)", skippedIds.size))
                    }
                }
                Button(onClick = onDismiss) { Text(tr("Done")) }
            }
            return@ModalBottomSheet
        }

        var query by remember(current.id) { mutableStateOf("") }
        var showRawSms by remember(current.id) { mutableStateOf(false) }
        var showCreditTab by remember(current.id) { mutableStateOf(current.type == TransactionType.CREDIT) }

        val suggestions = remember(current.id, allTransactions, customSpendNames, customCreditNames) {
            SmartCategorizer.suggest(
                target = current,
                history = allTransactions,
                customSpendNames = customSpendNames,
                customCreditNames = customCreditNames,
                limit = 4
            )
        }
        val similarCount = remember(current.id, allTransactions) {
            SmartCategorizer.countSimilarOtherTransactions(current, allTransactions)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = if (queueMode) tr("Quick Categorize (%1\$s left)", activeQueue.size) else tr("Categorize"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (queueMode) {
                        TextButton(onClick = { skippedIds = skippedIds + current.id }) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Skip"))
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = tr("Close"))
                    }
                }
            }

            // Transaction preview card
            AnimatedContent(
                targetState = current,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "QuickCatTxn"
            ) { txn ->
                val isCredit = txn.type == TransactionType.CREDIT
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = SmartCategorizer.displayTarget(txn),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    if (txn.isCreditCard) add(tr("💳 Credit Card"))
                                    txn.paymentMode?.let { add(it.label) }
                                    add(formatShortDate(txn.occurredAt))
                                }
                                Text(
                                    text = meta.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = (if (txn.isTransfer) "" else if (isCredit) "+" else "−") + "₹" + formatMoney(txn.amountPaise),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isCredit && !txn.isTransfer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }

                        if (similarCount > 0) {
                            Text(
                                text = tr("Choice also updates %1\$s similar transactions and remembers this merchant.", similarCount),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (!txn.rawBody.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { showRawSms = !showRawSms }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (showRawSms) txn.rawBody else txn.rawBody,
                                    maxLines = if (showRawSms) 8 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = if (showRawSms) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Smart suggestions row
            if (suggestions.isNotEmpty() && query.isBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = tr("Suggested for you"),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        suggestions.forEach { sug ->
                            val title = sug.customCategory ?: sug.category.label()
                            val catColor = getCategoryColor(context, sug.category, sug.customCategory)
                            val catBg = getCategoryBgColor(context, sug.category, sug.customCategory)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = catBg,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onCategorize(current, sug.category, sug.customCategory, sug.type)
                                        if (!queueMode) onDismiss()
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = if (sug.customCategory != null) Icons.AutoMirrored.Rounded.Label else getCategoryIcon(sug.category),
                                        contentDescription = null,
                                        tint = catColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                        Text(sug.reason, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Debit / Credit toggle + Search
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !showCreditTab,
                    onClick = { showCreditTab = false },
                    label = { Text(tr("Expense")) }
                )
                FilterChip(
                    selected = showCreditTab,
                    onClick = { showCreditTab = true },
                    label = { Text(tr("Income / Refund")) }
                )
                Spacer(Modifier.weight(1f))
                OutlinedButton(
                    onClick = {
                        onMarkTransfer(current, !current.isTransfer)
                        if (!queueMode) onDismiss()
                    },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (current.isTransfer) tr("Count as spend") else tr("Mark transfer"), style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(tr("Filter categories…")) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            val builtIns = remember(showCreditTab, query) {
                val base = if (showCreditTab) {
                    listOf(Category.INCOME, Category.REFUND, Category.TRANSFER, Category.OTHER)
                } else {
                    Category.entries.filter { it != Category.INCOME && it != Category.REFUND }
                }
                if (query.isBlank()) base
                else base.filter { it.label().contains(query.trim(), ignoreCase = true) || it.name.contains(query.trim(), ignoreCase = true) }
            }
            val customList = remember(showCreditTab, query, customSpendNames, customCreditNames) {
                val base = if (showCreditTab) customCreditNames else customSpendNames
                if (query.isBlank()) base else base.filter { it.contains(query.trim(), ignoreCase = true) }
            }

            if (customList.isNotEmpty()) {
                Text(
                    text = tr("Custom categories"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    customList.forEach { customName ->
                        val isSelected = current.customCategory == customName
                        val targetCat = if (showCreditTab) Category.INCOME else Category.OTHER
                        val targetType = if (showCreditTab) TransactionType.CREDIT else TransactionType.DEBIT
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onCategorize(current, targetCat, customName, targetType)
                                if (!queueMode) onDismiss()
                            },
                            label = { Text(customName) },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Rounded.Label, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            Text(
                text = tr("All categories"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.secondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                builtIns.forEach { cat ->
                    val isSelected = current.customCategory == null && current.category == cat
                    val color = getCategoryColor(cat)
                    val targetType = when {
                        cat == Category.INCOME || cat == Category.REFUND -> TransactionType.CREDIT
                        showCreditTab -> TransactionType.CREDIT
                        else -> TransactionType.DEBIT
                    }
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            onCategorize(current, cat, null, targetType)
                            if (!queueMode) onDismiss()
                        },
                        label = { Text(cat.label()) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(color.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = getCategoryIcon(cat),
                                    contentDescription = null,
                                    tint = color,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}
