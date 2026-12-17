package com.smartspend.ai.ui.components

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.rounded.Check
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionSource
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.ui.theme.*

@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun TransactionRow(
    transaction: Transaction,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onCategoryClick: (() -> Unit)? = null
) {
    val isCredit = transaction.type == TransactionType.CREDIT
    val context = androidx.compose.ui.platform.LocalContext.current
    val categoryColor = getCategoryColor(context, transaction.category, transaction.customCategory)
    val categoryBg = getCategoryBgColor(context, transaction.category, transaction.customCategory)

    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
        modifier = modifier.appear()
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .pressScale(0.98f)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Category Icon Badge (tap icon directly for 1-tap Axio-style recategorize)
            Surface(
                color = if (selected) MaterialTheme.colorScheme.primary else categoryBg,
                shape = CircleShape,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .then(
                        if (!selected && onCategoryClick != null) Modifier.clickable(onClick = onCategoryClick)
                        else Modifier
                    )
            ) {
                if (selected) Icon(
                    imageVector = androidx.compose.material.icons.Icons.Rounded.Check,
                    contentDescription = tr("Selected"),
                    modifier = Modifier.padding(10.dp),
                    tint = MaterialTheme.colorScheme.onPrimary
                ) else Icon(
                    imageVector = getCategoryIcon(transaction.category),
                    contentDescription = transaction.category.label(),
                    modifier = Modifier.padding(10.dp),
                    tint = categoryColor
                )
            }

            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = transaction.merchant ?: transaction.customCategory ?: transaction.category.label(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge
                )
                val details = buildList {
                    if (transaction.isTransfer) add(tr("⇄ Transfer"))
                    transaction.paymentMode?.let { if (it != com.smartspend.ai.data.PaymentMode.OTHER) add(it.label) }
                    if (!transaction.splitInfo.isNullOrBlank()) {
                        add(tr("✂️ Split"))
                    }
                    if (transaction.isCreditCard) {
                        add(tr("💳 Credit Card"))
                    } else if (!transaction.sender.isNullOrBlank()) {
                        add(transaction.sender.split("-").last())
                    }
                    add(transaction.category.label())
                    add(formatShortDate(transaction.occurredAt))
                    if (transaction.source == TransactionSource.STATEMENT) add(tr("Statement"))
                    if (transaction.source == TransactionSource.MANUAL) {
                        add(tr("Manual"))
                    }
                    
                }
                Text(
                    text = details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.secondary
                )
                if (!transaction.tags.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        transaction.tags!!.split(",").forEach { tag ->
                            if (tag.isNotBlank()) {
                                androidx.compose.foundation.layout.Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = tag.trim(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = (if (transaction.isTransfer) "" else if (isCredit) "+" else "−") + formatMoney(transaction.amountPaise),
                    fontWeight = FontWeight.Bold,
                    color = when {
                        transaction.isTransfer -> MaterialTheme.colorScheme.onSurfaceVariant
                        isCredit -> IncomeGreen
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    style = MaterialTheme.typography.bodyLarge
                )
                formatOriginalAmount(transaction)?.let {
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
