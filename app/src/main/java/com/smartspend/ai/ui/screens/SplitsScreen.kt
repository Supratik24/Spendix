package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.animatedPaise
import com.smartspend.ai.ui.theme.animatedFraction

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
    // Calculate You Get (people owe you for your DEBITs) and You Pay (you owe people for their CREDITs, though not strictly handled yet)
    // Assuming for now, DEBIT splits mean friends owe you, CREDIT splits mean you owe friends.
    val balances = remember(state.transactions) { com.smartspend.ai.domain.SettleUp.balances(state.transactions) }
    val youGet = balances.sumOf { it.owesYouPaise }
    val youPay = balances.sumOf { it.youOwePaise }
    val context = androidx.compose.ui.platform.LocalContext.current
    var requestFor by remember { mutableStateOf<com.smartspend.ai.domain.PersonBalance?>(null) }
    var settleFor by remember { mutableStateOf<com.smartspend.ai.domain.PersonBalance?>(null) }
    var detailsFor by remember { mutableStateOf<Direction?>(null) }

    val groups = remember(state.transactions) { com.smartspend.ai.domain.SplitGroups.build(state.transactions) }
    var settleGroupFor by remember { mutableStateOf<com.smartspend.ai.domain.SplitGroup?>(null) }
    val multiPerson = groups.any { it.names.size > 1 }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 120.dp)
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SummaryCard(tr("You get"), youGet, Color(0xFF4CAF50), Icons.Rounded.CallReceived,
                    tr("%1\$s people owe you", balances.count { it.netPaise > 0 }), Modifier.weight(1f)) { detailsFor = Direction.GET }
                SummaryCard(tr("You pay"), youPay, Color(0xFFF44336), Icons.Rounded.CallMade,
                    tr("You owe %1\$s people", balances.count { it.netPaise < 0 }), Modifier.weight(1f)) { detailsFor = Direction.PAY }
            }
        }

        if (groups.isEmpty()) {
            item {
                Text(
                    tr("No splits yet. Open a transaction and tap Split. Splitting again with the same people adds to the same group."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 32.dp)
                )
            }
        } else {
            item {
                Text(tr("Groups"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
            items(groups, key = { it.key }) { g ->
                SplitGroupCard(
                    group = g,
                    onOpen = { viewModel.selectTransaction(it) },
                    onRequest = balances.firstOrNull { g.names.size == 1 && com.smartspend.ai.domain.SplitGroups.norm(it.name) == g.key && it.netPaise > 0 }
                        ?.let { p -> { requestFor = p } },
                    onSettle = { settleGroupFor = g }
                )
            }
        }

        // With group splits, one person can appear in several groups; this is their total
        if (multiPerson && balances.isNotEmpty()) {
            item {
                Text(tr("By person"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
            }
            items(balances.take(12), key = { "p_" + it.name }) { p ->
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p.name, 32.dp)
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
    }

    detailsFor?.let { dir ->
        OweSheet(
            direction = dir,
            transactions = state.transactions,
            balances = balances,
            onDismiss = { detailsFor = null },
            onOpen = { detailsFor = null; viewModel.selectTransaction(it) },
            onRequest = { requestFor = it },
            onSettle = { settleFor = it },
        )
    }

    settleGroupFor?.let { g ->
        AlertDialog(
            onDismissRequest = { settleGroupFor = null },
            title = { Text(tr("Settle up with %1\$s?", g.names.joinToString(", "))) },
            text = { Text(tr("Marks all %1\$s open splits in this group as settled.", g.openCount)) },
            confirmButton = { TextButton(onClick = { viewModel.settleGroup(g.key); settleGroupFor = null }) { Text(tr("Settle")) } },
            dismissButton = { TextButton(onClick = { settleGroupFor = null }) { Text(tr("Cancel")) } }
        )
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

private enum class Direction { GET, PAY }

@Composable
private fun SummaryCard(label: String, amount: Long, color: Color, icon: androidx.compose.ui.graphics.vector.ImageVector, hint: String, modifier: Modifier, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        border = com.smartspend.ai.ui.theme.glassBorder(), modifier = modifier.appear().pressScale(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("₹" + formatMoney(animatedPaise(amount)), style = MaterialTheme.typography.titleLarge, color = color, fontWeight = FontWeight.Bold)
            Text(hint, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Who owes you (or whom you owe), person by person, with the open splits behind each amount. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OweSheet(
    direction: Direction,
    transactions: List<Transaction>,
    balances: List<com.smartspend.ai.domain.PersonBalance>,
    onDismiss: () -> Unit,
    onOpen: (Transaction) -> Unit,
    onRequest: (com.smartspend.ai.domain.PersonBalance) -> Unit,
    onSettle: (com.smartspend.ai.domain.PersonBalance) -> Unit,
) {
    val get = direction == Direction.GET
    val color = if (get) Color(0xFF4CAF50) else Color(0xFFF44336)
    val people = balances.filter { if (get) it.netPaise > 0 else it.netPaise < 0 }
    val total = people.sumOf { kotlin.math.abs(it.netPaise) }
    val zone = java.time.ZoneId.systemDefault()
    val fmt = remember { java.time.format.DateTimeFormatter.ofPattern("d MMM") }
    var open by remember { mutableStateOf(if (people.size == 1) people.first().name else null) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = if (com.smartspend.ai.ui.theme.isAppDark()) Color(0xFF14151A) else Color(0xFFF7F6F4),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            item {
                Text((if (get) tr("You get") else tr("You pay")).uppercase(), style = MaterialTheme.typography.labelSmall,
                    letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("₹" + formatMoney(total), fontSize = 34.sp, fontWeight = FontWeight.Light, color = color)
                Text(
                    if (get) tr("%1\$s people owe you. Tap a name to see what for.", people.size)
                    else tr("You owe %1\$s people. Tap a name to see what for.", people.size),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                if (people.isEmpty()) Text(if (get) tr("Nobody owes you anything right now.") else tr("You don't owe anyone right now. 🎉"),
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 24.dp))
            }
            items(people, key = { it.name }) { p ->
                val isOpen = open == p.name
                // This person's open shares, newest first
                val items = remember(transactions, p.name) {
                    val k = com.smartspend.ai.domain.SplitGroups.norm(p.name)
                    transactions.mapNotNull { t ->
                        val share = parseSplitInfo(t.splitInfo).firstOrNull { !it.settled && com.smartspend.ai.domain.SplitGroups.norm(it.name) == k } ?: return@mapNotNull null
                        t to (if (t.type == com.smartspend.ai.data.TransactionType.DEBIT) share.amountPaise else -share.amountPaise)
                    }.sortedByDescending { it.first.occurredAt }
                }
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (isOpen) 0.07f else 0.04f))
                        .animateContentSize()
                ) {
                    Row(
                        Modifier.fillMaxWidth().clickable { open = if (isOpen) null else p.name }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(p.name, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                            Text(tr("%1\$s open splits", items.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text("₹" + formatMoney(kotlin.math.abs(p.netPaise)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = color)
                    }
                    if (isOpen) {
                        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp)) {
                            items.forEach { (t, signed) ->
                                Row(
                                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = tr("Open transaction")) { onOpen(t) }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(t.merchant ?: tr("Transaction"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        Text(java.time.Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate().format(fmt) + " · " + tr("total ₹%1\$s", formatMoney(t.amountPaise)),
                                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text((if (signed >= 0) "+₹" else "−₹") + formatMoney(kotlin.math.abs(signed)), style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold, color = if (signed >= 0) Color(0xFF4CAF50) else Color(0xFFF44336))
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                                if (get) TextButton(onClick = { onRequest(p) }) { Text(tr("Request")) }
                                FilledTonalButton(onClick = { onSettle(p) }) { Text(tr("Settle up")) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Avatar(name: String, size: androidx.compose.ui.unit.Dp, ring: Color? = null) =
    com.smartspend.ai.ui.components.PersonAvatar(name, size, ring = ring)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SplitGroupCard(
    group: com.smartspend.ai.domain.SplitGroup,
    onOpen: (Transaction) -> Unit,
    onRequest: (() -> Unit)?,
    onSettle: () -> Unit,
) {
    var showAll by remember(group.key) { mutableStateOf(false) }
    var expanded by androidx.compose.runtime.saveable.rememberSaveable(group.key) { mutableStateOf(false) }
    val chevron by androidx.compose.animation.core.animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val net = group.netPaise
    val zone = java.time.ZoneId.systemDefault()
    val fmt = remember { java.time.format.DateTimeFormatter.ofPattern("d MMM") }
    val green = Color(0xFF4CAF50); val red = Color(0xFFF44336)
    Card(
        border = com.smartspend.ai.ui.theme.glassBorder(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .clickable(onClickLabel = if (expanded) tr("Hide details") else tr("Show details")) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Overlapping avatars for everyone in the group
                Box(Modifier.width((36 + 20 * (group.names.size.coerceAtMost(3) - 1)).dp).height(36.dp)) {
                    group.names.take(3).forEachIndexed { i, n ->
                        Box(Modifier.padding(start = (20 * i).dp)) { Avatar(n, 36.dp, ring = MaterialTheme.colorScheme.surface) }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (group.names.size <= 3) group.names.joinToString(", ")
                        else tr("%1\$s and %2\$s more", group.names.take(2).joinToString(", "), group.names.size - 2),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Text(
                        tr("%1\$s splits · last %2\$s", group.transactions.size,
                            java.time.Instant.ofEpochMilli(group.lastAt).atZone(zone).toLocalDate().format(fmt)),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    when {
                        group.settled -> Text(tr("Settled ✓"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        net >= 0 -> {
                            Text("₹" + formatMoney(animatedPaise(net)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = green)
                            Text(if (group.names.size > 1) tr("they owe you") else tr("owes you"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        else -> {
                            Text("₹" + formatMoney(animatedPaise(-net)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = red)
                            Text(tr("you owe"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp).size(22.dp).graphicsLayer { rotationZ = chevron })
            }

            // Details only when the group is opened
            androidx.compose.animation.AnimatedVisibility(
                expanded,
                enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut()
            ) {
            Column {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Group of 2+: how much each person owes across all the group's splits
            if (group.names.size > 1) {
                val perPerson = remember(group) {
                    group.names.map { n ->
                        val k = com.smartspend.ai.domain.SplitGroups.norm(n)
                        var open = 0L; var all = 0L
                        group.transactions.forEach { t ->
                            parseSplitInfo(t.splitInfo).filter { com.smartspend.ai.domain.SplitGroups.norm(it.name) == k }.forEach { e ->
                                val signed = if (t.type == com.smartspend.ai.data.TransactionType.DEBIT) e.amountPaise else -e.amountPaise
                                all += e.amountPaise
                                if (!e.settled) open += signed
                            }
                        }
                        Triple(n, open, all)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(tr("Who owes what").uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                perPerson.forEach { (n, open, all) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(n, 26.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(n, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            Text(tr("₹%1\$s shared in total", formatMoney(all)), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        when {
                            open > 0 -> Text(tr("owes ₹%1\$s", formatMoney(open)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = green)
                            open < 0 -> Text(tr("you owe ₹%1\$s", formatMoney(-open)), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = red)
                            else -> Text(tr("Settled ✓"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            val shown = if (showAll) group.transactions else group.transactions.take(3)
            shown.forEach { t ->
                val entries = parseSplitInfo(t.splitInfo)
                val theirShare = entries.sumOf { it.amountPaise }
                val done = entries.all { it.settled }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = tr("Open transaction")) { onOpen(t) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(t.merchant ?: tr("Transaction"), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(
                            java.time.Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate().format(fmt) + " · " + tr("total ₹%1\$s", formatMoney(t.amountPaise)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        // How this one was split: you and each person, with their share
                        Spacer(Modifier.height(6.dp))
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ShareChip(tr("You"), "You", (t.amountPaise - theirShare).coerceAtLeast(0), settled = false, isYou = true)
                            entries.forEach { e -> ShareChip(e.name.substringBefore(' '), e.name, e.amountPaise, e.settled, isYou = false) }
                        }
                    }
                    Text(
                        "₹" + formatMoney(theirShare),
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        color = when {
                            done -> MaterialTheme.colorScheme.onSurfaceVariant
                            t.type == com.smartspend.ai.data.TransactionType.DEBIT -> green
                            else -> red
                        },
                        textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
                    )
                }
            }
            if (group.transactions.size > 3) {
                TextButton(onClick = { showAll = !showAll }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (showAll) tr("Show less") else tr("Show all %1\$s", group.transactions.size))
                }
            }
            if (!group.settled) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    if (onRequest != null) TextButton(onClick = onRequest) { Text(tr("Request")) }
                    FilledTonalButton(onClick = onSettle) { Text(tr("Settle up")) }
                }
            }
            }
            }
        }
    }
}

/** A small pill: avatar, first name and that person's share of one transaction. */
@Composable
private fun ShareChip(label: String, avatarName: String, amountPaise: Long, settled: Boolean, isYou: Boolean) {
    Row(
        Modifier.clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = if (isYou) 0.05f else 0.08f))
            .padding(start = 3.dp, end = 10.dp, top = 3.dp, bottom = 3.dp)
            .androidx_semantics(label, amountPaise, settled),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(avatarName, 20.dp)
        Spacer(Modifier.width(6.dp))
        Text(
            "$label ₹${formatMoney(amountPaise)}" + if (settled) " ✓" else "",
            style = MaterialTheme.typography.labelMedium,
            color = if (settled || isYou) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

private fun Modifier.androidx_semantics(label: String, amountPaise: Long, settled: Boolean): Modifier =
    this.then(androidx.compose.ui.Modifier.semantics(mergeDescendants = true) {
        contentDescription = tr("%1\$s: ₹%2\$s", label, formatMoney(amountPaise)) + if (settled) tr(", settled") else ""
    })
