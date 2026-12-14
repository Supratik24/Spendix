package com.smartspend.ai.ui.screens

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.Close
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.parseSplitInfo
import com.smartspend.ai.ui.components.TransactionRow
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.model.SpendUiState
import com.smartspend.ai.ui.viewmodel.SpendViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitsScreen(
    state: SpendUiState,
    viewModel: SpendViewModel,
    modifier: Modifier = Modifier
) {
    val splitTxns = state.transactions.filter { !it.splitInfo.isNullOrBlank() }
    
    // Calculate You Get (people owe you for your DEBITs) and You Pay (you owe people for their CREDITs, though not strictly handled yet)
    // Assuming for now, DEBIT splits mean friends owe you, CREDIT splits mean you owe friends.
    val balances = remember(state.transactions) { com.smartspend.ai.domain.SettleUp.balances(state.transactions) }
    val youGet = balances.sumOf { it.owesYouPaise }
    val youPay = balances.sumOf { it.youOwePaise }
    val context = androidx.compose.ui.platform.LocalContext.current
    var requestFor by remember { mutableStateOf<com.smartspend.ai.domain.PersonBalance?>(null) }
    var settleFor by remember { mutableStateOf<com.smartspend.ai.domain.PersonBalance?>(null) }

    Scaffold(
        modifier = modifier
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // You get card
                Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(tr("You get"), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatMoney(youGet), style = MaterialTheme.typography.titleLarge, color = Color(0xFF4CAF50), fontWeight = FontWeight.Bold)
                            Icon(Icons.Rounded.CallReceived, contentDescription = null, tint = Color(0xFF4CAF50), modifier = Modifier.size(16.dp).padding(start = 4.dp))
                        }
                    }
                }
                // You pay card
                Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(tr("You pay"), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatMoney(youPay), style = MaterialTheme.typography.titleLarge, color = Color(0xFFF44336), fontWeight = FontWeight.Bold)
                            Icon(Icons.Rounded.CallMade, contentDescription = null, tint = Color(0xFFF44336), modifier = Modifier.size(16.dp).padding(start = 4.dp))
                        }
                    }
                }
            }
            
            if (balances.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(tr("Settle up"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))
                balances.take(8).forEach { p ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) { Text(p.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?", color = MaterialTheme.colorScheme.onPrimaryContainer) }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (p.netPaise >= 0) tr("owes you ₹%1\$s", formatMoney(p.netPaise)) else tr("you owe ₹%1\$s", formatMoney(-p.netPaise)),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (p.netPaise >= 0) Color(0xFF4CAF50) else Color(0xFFF44336)
                            )
                        }
                        if (p.netPaise > 0) TextButton(onClick = { requestFor = p }) { Text(tr("Request")) }
                        TextButton(onClick = { settleFor = p }) { Text(tr("Settle")) }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            
            Text(tr("Split Transactions"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(8.dp))
            
            if (splitTxns.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(tr("No active splits"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(splitTxns, key = { it.id }) { txn ->
                        Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                            onClick = { viewModel.selectTransaction(txn) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                TransactionRow(
                                    transaction = txn,
                                    onClick = { viewModel.selectTransaction(txn) }
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(tr("Shared with:"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    TextButton(
                                        onClick = { viewModel.saveSplitInfo(txn.id, null) },
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier.height(24.dp)
                                    ) {
                                        Text(tr("Clear All"), fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                                val splits = parseSplitInfo(txn.splitInfo)
                                splits.forEach { split ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(split.name.firstOrNull()?.uppercaseChar()?.toString() ?: "?", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(split.name + if (split.settled) tr(" · settled") else "", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        Text(formatMoney(split.amountPaise), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (txn.type == com.smartspend.ai.data.TransactionType.DEBIT) Color(0xFF4CAF50) else Color(0xFFF44336))
                                        IconButton(
                                            onClick = {
                                                val newSplits = splits.filter { it.name != split.name }
                                                viewModel.saveSplitInfo(txn.id, com.smartspend.ai.data.encodeSplitInfo(newSplits))
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(androidx.compose.material.icons.Icons.Default.Close, contentDescription = tr("Remove"), modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    settleFor?.let { p ->
        AlertDialog(
            onDismissRequest = { settleFor = null },
            title = { Text(tr("Settle up with %1\$s?", p.name)) },
            text = { Text(tr("Marks all %1\$s open split%2\$s with %3\$s as settled.", p.openItems, if (p.openItems > 1) "s" else "", p.name)) },
            confirmButton = { TextButton(onClick = { viewModel.settleAllWith(p.name); settleFor = null }) { Text(tr("Settle")) } },
            dismissButton = { TextButton(onClick = { settleFor = null }) { Text(tr("Cancel")) } }
        )
    }
    requestFor?.let { p ->
        UpiRequestDialog(person = p, context = context, onDismiss = { requestFor = null })
    }
}

/** Builds a "please pay me" message with a UPI link and opens the share sheet. */
@Composable
private fun UpiRequestDialog(person: com.smartspend.ai.domain.PersonBalance, context: android.content.Context, onDismiss: () -> Unit) {
    val prefs = context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
    var upiId by remember { mutableStateOf(prefs.getString("my_upi_id", "") ?: "") }
    val valid = upiId.trim().matches(Regex("[A-Za-z0-9._-]{2,}@[A-Za-z]{2,}"))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Request ₹%1\$s from %2\$s", formatMoney(person.netPaise), person.name)) },
        text = {
            Column {
                Text(tr("Your UPI ID goes into the payment link so %1\$s can pay you in one tap.", person.name), style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(upiId, { upiId = it }, label = { Text(tr("Your UPI ID (e.g. name@okhdfc)")) }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                prefs.edit().putString("my_upi_id", upiId.trim()).apply()
                val myName = prefs.getString("user_name", null) ?: tr("Spendix user")
                val amount = java.math.BigDecimal.valueOf(person.netPaise, 2).toPlainString()
                val link = android.net.Uri.Builder().scheme("upi").authority("pay")
                    .appendQueryParameter("pa", upiId.trim())
                    .appendQueryParameter("pn", myName)
                    .appendQueryParameter("am", amount)
                    .appendQueryParameter("cu", "INR")
                    .appendQueryParameter("tn", tr("Split settle-up"))
                    .build().toString()
                val text = tr("Hi %1\$s, settling our shared expenses: you owe me ₹%2\$s.\nPay with UPI: %3\$s", person.name, formatMoney(person.netPaise), link)
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
                context.startActivity(android.content.Intent.createChooser(send, tr("Send request")))
                onDismiss()
            }) { Text(tr("Share")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } }
    )
}
