package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.QuickTemplate
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.ui.dialogs.CategoryDropdown

fun QuickTemplate.chipText(): String = "$label ₹${formatMoney(amountPaise)}"

/** One-tap entries ("Chai ₹20"). Tap adds it right away; "Edit" manages the list. */
@Composable
fun QuickAddRow(
    templates: List<QuickTemplate>,
    onUse: (QuickTemplate) -> Unit,
    onSave: (QuickTemplate) -> Unit,
    onDelete: (Long) -> Unit
) {
    var managing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<QuickTemplate?>(null) }
    var creating by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(tr("Quick add"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (templates.isNotEmpty()) TextButton(onClick = { managing = true }) { Text(tr("Edit")) }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            templates.forEach { t ->
                SuggestionChip(onClick = { onUse(t) }, label = { Text(t.chipText()) })
            }
            AssistChip(
                onClick = { creating = true },
                label = { Text(if (templates.isEmpty()) tr("Add a shortcut like \"Chai ₹20\"") else tr("New")) },
                leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }
    }

    if (managing) {
        AlertDialog(
            onDismissRequest = { managing = false },
            title = { Text(tr("Quick add shortcuts")) },
            text = {
                Column {
                    templates.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(t.chipText(), style = MaterialTheme.typography.bodyLarge)
                                Text(tr("%1\$s · %2\$s · used %3\$s×", t.category.label(), t.paymentMode.label, t.useCount), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { editing = t }) { Icon(Icons.Rounded.Edit, contentDescription = tr("Edit %1\$s", t.label)) }
                            IconButton(onClick = { onDelete(t.id) }) { Icon(Icons.Rounded.Delete, contentDescription = tr("Delete %1\$s", t.label)) }
                        }
                    }
                    Text(
                        tr("The 3 you use most also appear on the home screen widget."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = { TextButton(onClick = { managing = false }) { Text(tr("Done")) } }
        )
    }

    if (creating || editing != null) {
        TemplateDialog(
            initial = editing,
            onDismiss = { creating = false; editing = null },
            onSave = { onSave(it); creating = false; editing = null }
        )
    }
}

@Composable
fun TemplateDialog(initial: QuickTemplate?, onDismiss: () -> Unit, onSave: (QuickTemplate) -> Unit) {
    var label by remember { mutableStateOf(initial?.label ?: "") }
    var amount by remember { mutableStateOf(initial?.let { java.math.BigDecimal(it.amountPaise).movePointLeft(2).stripTrailingZeros().toPlainString() } ?: "") }
    var category by remember { mutableStateOf(initial?.category ?: Category.FOOD) }
    var custom by remember { mutableStateOf(initial?.customCategory) }
    var mode by remember { mutableStateOf(initial?.paymentMode ?: PaymentMode.CASH) }
    val paise = amount.trim().toBigDecimalOrNull()?.movePointRight(2)?.toLong()?.takeIf { it > 0 }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) tr("New shortcut") else tr("Edit shortcut")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(label, { label = it.take(20) }, label = { Text(tr("Name (e.g. Chai, Metro)")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text(tr("Amount")) }, prefix = { Text("₹") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
                CategoryDropdown(selected = category, selectedCustom = custom, isCredit = false, onSelect = { c, cc, _ -> category = c; custom = cc })
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.CARD).forEach { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = label.isNotBlank() && paise != null, onClick = {
                onSave(
                    QuickTemplate(
                        id = initial?.id ?: 0, label = label.trim(), amountPaise = paise!!, type = TransactionType.DEBIT,
                        category = category, customCategory = custom, paymentMode = mode, useCount = initial?.useCount ?: 0
                    )
                )
            }) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}
