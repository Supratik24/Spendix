package com.smartspend.ai.ui.components

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.data.Category
import com.smartspend.ai.ui.theme.getCategoryBgColor
import com.smartspend.ai.ui.theme.getCategoryColor

@Composable
fun SpendingBreakdown(
    spendingByCategory: List<Pair<Category, Long>>,
    totalSpentPaise: Long,
    highlightedCategory: Category?,
    onCategoryClick: (Category) -> Unit,
    onClearHighlight: () -> Unit,
    modifier: Modifier = Modifier,
    customSpendingByName: List<Pair<String, Long>> = emptyList(),
    selectedCustomCategory: String? = null,
    onCustomCategoryClick: (String) -> Unit = {},
    cardSpendingByCategory: List<Pair<Category, Long>> = emptyList(),
    cardCustomSpendingByName: List<Pair<String, Long>> = emptyList(),
    cardSpentPaise: Long = 0L,
    combinedSpendingByCategory: List<Pair<Category, Long>> = emptyList(),
    combinedCustomSpendingByName: List<Pair<String, Long>> = emptyList(),
    combinedTotalPaise: Long = totalSpentPaise
) {
    val hasSeparateCard = cardSpentPaise > 0L && (cardSpendingByCategory.isNotEmpty() || cardCustomSpendingByName.isNotEmpty())
    var scopeIdx by remember { mutableStateOf(0) }
    val activeScope = if (hasSeparateCard) scopeIdx else 1

    val displayCategories = when (activeScope) {
        0 -> combinedSpendingByCategory.ifEmpty { spendingByCategory }
        2 -> cardSpendingByCategory
        else -> spendingByCategory
    }
    val displayCustom = when (activeScope) {
        0 -> combinedCustomSpendingByName.ifEmpty { customSpendingByName }
        2 -> cardCustomSpendingByName
        else -> customSpendingByName
    }
    val displayTotal = when (activeScope) {
        0 -> combinedTotalPaise
        2 -> cardSpentPaise
        else -> totalSpentPaise
    }

    if (displayCategories.isEmpty() && displayCustom.isEmpty() && !hasSeparateCard) return

    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = tr("Spending Breakdown"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = tr("Tap a slice or category to inspect"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                AnimatedVisibility(visible = highlightedCategory != null || selectedCustomCategory != null) {
                    SuggestionChip(
                        onClick = onClearHighlight,
                        label = { Text(tr("Clear filter"), fontSize = 11.sp) },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = SuggestionChipDefaults.suggestionChipColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }
            }

            if (hasSeparateCard) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(tr("All"), tr("Bank"), tr("Card")).forEachIndexed { idx, label ->
                        FilterChip(
                            selected = scopeIdx == idx,
                            onClick = { scopeIdx = idx },
                            label = { Text(label, fontSize = 12.sp) },
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
                Text(
                    text = when {
                        scopeIdx == 2 -> tr("Credit card: ₹%1\$s (not in bank debits)", formatMoney(cardSpentPaise))
                        scopeIdx == 1 -> tr("Bank debits: ₹%1\$s", formatMoney(totalSpentPaise))
                        totalSpentPaise == 0L -> tr("Card: ₹%1\$s (not in bank debits)", formatMoney(cardSpentPaise))
                        else -> tr("Bank ₹%1\$s · Card ₹%2\$s (card excluded from balance)", formatMoney(totalSpentPaise), formatMoney(cardSpentPaise))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(18.dp))

            // Centered Donut Chart
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                DonutChart(
                    data = displayCategories,
                    totalSpentPaise = displayTotal,
                    highlightedCategory = highlightedCategory,
                    onCategoryClick = onCategoryClick
                )
            }

            Spacer(Modifier.height(20.dp))

            // Category progress cards
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                displayCategories.forEach { (category, amount) ->
                    CategoryProgressRow(
                        category = category,
                        amount = amount,
                        totalSpent = displayTotal,
                        isHighlighted = category == highlightedCategory,
                        isDimmed = highlightedCategory != null && category != highlightedCategory,
                        onClick = { onCategoryClick(category) }
                    )
                }
                if (displayCustom.isNotEmpty()) {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                    )
                    Text(
                        text = tr("Custom categories"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    displayCustom.forEach { (name, amount) ->
                        val isSel = selectedCustomCategory == name
                        val pct = if (displayTotal > 0) ((amount * 100f) / displayTotal).toInt() else 0
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .pressScale(0.98f)
                                .clickable { onCustomCategoryClick(name) }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Label,
                                    contentDescription = name,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = formatMoney(amount),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "$pct%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryProgressRow(
    category: Category,
    amount: Long,
    totalSpent: Long,
    isHighlighted: Boolean,
    isDimmed: Boolean,
    onClick: () -> Unit
) {
    val categoryColor = getCategoryColor(category)
    val percentage = if (totalSpent > 0) (amount.toFloat() / totalSpent.toFloat()) else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = percentage,
        animationSpec = tween(durationMillis = 600),
        label = "ProgressAnimation"
    )

    val rowBgColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> categoryColor.copy(alpha = 0.12f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "RowBgColor"
    )

    val alpha = if (isDimmed) 0.4f else 1f

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = rowBgColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .pressScale(0.98f)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = getCategoryBgColor(category).copy(alpha = alpha * 0.2f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = getCategoryIcon(category),
                        contentDescription = category.label(),
                        tint = categoryColor.copy(alpha = alpha),
                        modifier = Modifier.padding(8.dp)
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = category.label(),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatMoney(amount),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                    )
                    Text(
                        text = "${(percentage * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = categoryColor.copy(alpha = alpha),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            // Animated progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.Gray.copy(alpha = 0.12f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(categoryColor.copy(alpha = alpha))
                )
            }
        }
    }
}
