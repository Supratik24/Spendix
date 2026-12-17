package com.smartspend.ai.ui.dialogs

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.horizontalScroll

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.ui.components.label

data class ManualEntry(
    val amount: String,
    val type: TransactionType,
    val category: Category,
    val merchant: String,
    val customCategory: String?,
    val currency: String,
    val inrPerUnit: String?,
    val occurredAt: Long,
    val paymentMode: com.smartspend.ai.data.PaymentMode = com.smartspend.ai.data.PaymentMode.CASH,
    val saveAsTemplate: Boolean = false
)

/** Modes offered when adding by hand (ATM is only for detected withdrawals). */
private val MANUAL_PAYMENT_MODES = listOf(
    com.smartspend.ai.data.PaymentMode.CASH, com.smartspend.ai.data.PaymentMode.UPI,
    com.smartspend.ai.data.PaymentMode.CARD, com.smartspend.ai.data.PaymentMode.NETBANKING,
    com.smartspend.ai.data.PaymentMode.OTHER
)

/** Currencies offered for trips; amounts are converted to ₹ with a rate the user enters. */
val SUPPORTED_CURRENCIES = listOf("INR", "USD", "EUR", "GBP", "AED", "SGD", "THB", "JPY", "AUD", "CAD", "LKR", "NPR", "MYR")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualTransactionDialog(
    onDismiss: () -> Unit,
    lastFxRate: (String) -> String? = { null },
    onSave: (ManualEntry) -> Unit
) {
    var amount by remember { mutableStateOf("") }
    var merchant by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(TransactionType.DEBIT) }
    var category by remember { mutableStateOf(Category.OTHER) }
    var customCategory by remember { mutableStateOf<String?>(null) }
    var currency by remember { mutableStateOf("INR") }
    var rate by remember { mutableStateOf("") }
    var currencyMenu by remember { mutableStateOf(false) }
    val zone = java.time.ZoneId.systemDefault()
    var date by remember { mutableStateOf(java.time.LocalDate.now()) }
    var showDatePicker by remember { mutableStateOf(false) }
    var paymentMode by remember { mutableStateOf(com.smartspend.ai.data.PaymentMode.CASH) }
    var saveAsTemplate by remember { mutableStateOf(false) }

    val amountValue = amount.trim().replace(",", "").toBigDecimalOrNull()
    val rateValue = rate.trim().toBigDecimalOrNull()
    val isForeign = currency != "INR"
    val canSave = amountValue?.signum() == 1 && (!isForeign || rateValue?.signum() == 1)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Add transaction")) },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text(tr("Amount")) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Box {
                        OutlinedButton(onClick = { currencyMenu = true }) { Text(currency) }
                        DropdownMenu(expanded = currencyMenu, onDismissRequest = { currencyMenu = false }) {
                            SUPPORTED_CURRENCIES.forEach { c ->
                                DropdownMenuItem(text = { Text(c) }, onClick = {
                                    currency = c
                                    rate = if (c == "INR") "" else lastFxRate(c) ?: ""
                                    currencyMenu = false
                                })
                            }
                        }
                    }
                }
                if (isForeign) {
                    OutlinedTextField(
                        value = rate,
                        onValueChange = { rate = it },
                        label = { Text(tr("₹ per 1 %1\$s", currency)) },
                        singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                        supportingText = {
                            if (amountValue != null && rateValue != null)
                                Text("= ₹${com.smartspend.ai.ui.components.formatMoney(amountValue.multiply(rateValue).movePointRight(2).toLong())}")
                            else Text(tr("Enter today's exchange rate"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = merchant,
                    onValueChange = { merchant = it },
                    label = { Text(tr("Merchant or note")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                TypeSelector(selected = type, onSelect = { nextType ->
                    if (nextType != type) {
                        type = nextType
                        customCategory = null
                        category = if (nextType == TransactionType.CREDIT) {
                            if (category == Category.INCOME || category == Category.REFUND || category == Category.TRANSFER || category == Category.OTHER) category else Category.INCOME
                        } else {
                            if (category == Category.INCOME || category == Category.REFUND) Category.OTHER else category
                        }
                    }
                })
                Text(tr("Paid with"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState())
                ) {
                    MANUAL_PAYMENT_MODES.forEach { m ->
                        FilterChip(selected = paymentMode == m, onClick = { paymentMode = m }, label = { Text(m.label) })
                    }
                }
                if (paymentMode == com.smartspend.ai.data.PaymentMode.CASH && type == TransactionType.DEBIT) {
                    Text(
                        tr("Comes out of your cash wallet"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                CategoryDropdown(
                    selected = category,
                    selectedCustom = customCategory,
                    isCredit = type == TransactionType.CREDIT,
                    onSelect = { cat, custom, selType ->
                        category = cat
                        customCategory = custom
                        type = selType
                    }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val today = java.time.LocalDate.now()
                    FilterChip(selected = date == today, onClick = { date = today }, label = { Text(tr("Today")) })
                    FilterChip(selected = date == today.minusDays(1), onClick = { date = today.minusDays(1) }, label = { Text(tr("Yesterday")) })
                    FilterChip(
                        selected = date != today && date != today.minusDays(1),
                        onClick = { showDatePicker = true },
                        label = { Text(if (date != today && date != today.minusDays(1)) date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM")) else tr("Pick date")) }
                    )
                }
                if (!isForeign) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = saveAsTemplate, onCheckedChange = { saveAsTemplate = it })
                        Text(tr("Also save as a quick-add shortcut"), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val time = if (date == java.time.LocalDate.now()) System.currentTimeMillis()
                        else date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
                    onSave(ManualEntry(amount, type, category, merchant, customCategory, currency, rate.takeIf { isForeign }, time, paymentMode, saveAsTemplate && !isForeign))
                },
                enabled = canSave
            ) {
                Text(tr("Save"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancel"))
            }
        }
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= System.currentTimeMillis()
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        date = java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneOffset.UTC).toLocalDate()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(tr("Cancel")) } }
        ) { DatePicker(state = pickerState) }
    }
}

@Composable
private fun TypeSelector(
    selected: TransactionType,
    onSelect: (TransactionType) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == TransactionType.DEBIT,
            onClick = { onSelect(TransactionType.DEBIT) },
            label = { Text(tr("Expense")) }
        )
        FilterChip(
            selected = selected == TransactionType.CREDIT,
            onClick = { onSelect(TransactionType.CREDIT) },
            label = { Text(tr("Income")) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryDropdown(
    selected: Category,
    selectedCustom: String? = null,
    isCredit: Boolean? = null,
    onSelect: (Category, String?, com.smartspend.ai.data.TransactionType) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
    
    val spendCustom = prefs.getString("custom_spend_categories", "") ?: ""
    val creditCustom = prefs.getString("custom_credit_categories", "") ?: ""
    
    val spendList = remember(spendCustom) {
        spendCustom.split(",").filter { it.isNotBlank() }.map { it.substringBefore("|").trim() }.distinct()
    }
    val creditList = remember(creditCustom) {
        creditCustom.split(",").filter { it.isNotBlank() }.map { it.substringBefore("|").trim() }.distinct()
    }
    val builtinCategories = remember(isCredit) {
        when (isCredit) {
            true -> listOf(Category.INCOME, Category.REFUND, Category.TRANSFER, Category.OTHER)
            false -> Category.entries.filter { it != Category.INCOME && it != Category.REFUND }
            null -> Category.entries.toList()
        }
    }
    val customItems = remember(spendList, creditList, isCredit) {
        when (isCredit) {
            true -> creditList.map { it to TransactionType.CREDIT }
            false -> spendList.map { it to TransactionType.DEBIT }
            null -> spendList.map { it to TransactionType.DEBIT } + creditList.filter { it !in spendList }.map { it to TransactionType.CREDIT }
        }
    }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth()
    ) {
        OutlinedTextField(
            value = selectedCustom ?: selected.label(),
            onValueChange = {},
            readOnly = true,
            label = { Text(tr("Category")) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 300.dp)
        ) {
            builtinCategories.forEach { cat ->
                DropdownMenuItem(
                    text = { Text(cat.label()) },
                    onClick = {
                        val cType = if (cat == Category.INCOME || cat == Category.REFUND) TransactionType.CREDIT
                        else if (isCredit == true) TransactionType.CREDIT
                        else TransactionType.DEBIT
                        onSelect(cat, null, cType)
                        expanded = false
                    }
                )
            }
            if (customItems.isNotEmpty()) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 8.dp))
                customItems.forEach { (customName, cType) ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (isCredit == null && cType == TransactionType.CREDIT) "$customName (${tr("Credit")})"
                                else customName
                            )
                        },
                        onClick = {
                            onSelect(Category.OTHER, customName, cType)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}
