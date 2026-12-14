package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.animatedPaise
import com.smartspend.ai.ui.theme.animatedFraction

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import android.Manifest
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.data.SplitEntry
import com.smartspend.ai.data.parseSplitInfo
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.getCategoryIcon
import com.smartspend.ai.ui.components.label
import com.smartspend.ai.ui.theme.*
import com.smartspend.ai.ui.viewmodel.SpendViewModel
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter



// Parses "Name:amount,Name2:amount2" stored in splitInfo


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransactionDetailsScreen(
    transaction: Transaction,
    viewModel: SpendViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val isCredit = transaction.type == TransactionType.CREDIT
    var showMenu by remember { mutableStateOf(false) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var showSplitDialog by remember { mutableStateOf(false) }

    // Notes state — editable
    var notesText by remember(transaction.id) { mutableStateOf(transaction.notes ?: "") }
    var notesFocused by remember { mutableStateOf(false) }

    // Tags state
    val currentTags = remember(transaction.tags) {
        transaction.tags?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }?.toMutableStateList()
            ?: mutableStateListOf()
    }
    
    

    // Split entries from splitInfo field
    val splitEntries = remember(transaction.splitInfo) { parseSplitInfo(transaction.splitInfo) }

    // Contacts permission
    var hasContactsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        )
    }
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasContactsPermission = granted
        // Without contacts you can still type names in
        showSplitDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isCredit) tr("Credit transaction") else tr("Debit transaction")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr("Back"))
                    }
                },
                actions = {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = tr("More options"))
                    }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(tr("Change Category")) },
                            onClick = { showMenu = false; showCategoryDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Delete Transaction")) },
                            onClick = {
                                showMenu = false
                                viewModel.delete(transaction.id)
                                onBack()
                            }
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── Header Card ─────────────────────────────────────────────────
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.appear().fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = transaction.merchant ?: transaction.category.label(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.Start)
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = (if (transaction.isTransfer) "" else if (isCredit) "+" else "−") + "₹${formatMoney(transaction.amountPaise)}",
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (transaction.isTransfer) MaterialTheme.colorScheme.onSurfaceVariant else if (isCredit) IncomeGreen else MaterialTheme.colorScheme.onSurface
                    )
                    com.smartspend.ai.ui.components.formatOriginalAmount(transaction)?.let {
                        Text(tr("Paid %1\$s", it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = if (isCredit) IncomeGreen.copy(alpha = 0.2f) else MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = (if (isCredit) tr("Credit") else tr("Debit")) + if (transaction.isTransfer) tr(" · Transfer") else "",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            color = if (isCredit) IncomeGreen else MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    val dateStr = Instant.ofEpochMilli(transaction.occurredAt)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy  •  h:mm a"))
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (transaction.isCreditCard) {
                        Spacer(Modifier.height(6.dp))
                        Text(tr("💳 Credit Card"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // ── Merchant page, refund link, tax section ─────────────────────
            TransactionLinks(transaction, viewModel)

            // ── Sender / Category ────────────────────────────────────────────
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.appear().fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(getCategoryColor(context, transaction.category, transaction.customCategory).copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (transaction.customCategory != null) {
                            Text(transaction.customCategory.take(1).uppercase(), color = getCategoryColor(context, transaction.category, transaction.customCategory), style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        } else {
                            Icon(getCategoryIcon(transaction.category), contentDescription = null, tint = getCategoryColor(context, transaction.category, transaction.customCategory))
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(transaction.sender ?: tr("Manual Entry"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(transaction.customCategory ?: transaction.category.label(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { showCategoryDialog = true }) { Text(tr("Edit")) }
                }
            }

            // ── Transfer & payment mode ──────────────────────────────────────
            TransferAndModeCard(transaction, viewModel)

            // ── Notes ────────────────────────────────────────────────────────
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.appear().fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Notes"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(8.dp))
                    BasicTextField(
                        value = notesText,
                        onValueChange = { notesText = it },
                        modifier = Modifier.fillMaxWidth().onFocusChanged { fs ->
                            if (notesFocused && !fs.isFocused) viewModel.saveNotes(transaction.id, notesText)
                            notesFocused = fs.isFocused
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        decorationBox = { inner ->
                            Box {
                                if (notesText.isEmpty()) Text(tr("Tap to add a note..."), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                inner()
                            }
                        }
                    )
                    if (notesFocused) {
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { viewModel.saveNotes(transaction.id, notesText); notesFocused = false }) { Text(tr("Save")) }
                        }
                    }
                }
            }

            // ── Tags ─────────────────────────────────────────────────────────
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.appear().fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.LocalOffer, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Tags"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(10.dp))
                    val prefs = context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
                    val customTagsStr = prefs.getString("custom_tags", "") ?: ""
                    val prefTags = customTagsStr.split(",").filter { it.isNotBlank() }.map { it.trim() }
                    val allTagOptions = (prefTags + currentTags).distinct()
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(allTagOptions) { tag ->
                            val selected = tag in currentTags
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    if (selected) currentTags.remove(tag) else currentTags.add(tag)
                                    viewModel.saveTags(transaction.id, currentTags.toList())
                                },
                                label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                                )
                            )
                        }
                        
                    }
                }
            }

            // ── Split Expenses ────────────────────────────────────────────────
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.appear().fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.People, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Split Expenses"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        if (splitEntries.isNotEmpty()) {
                            TextButton(onClick = { viewModel.saveSplitInfo(transaction.id, null) }) {
                                Text(tr("Remove"), color = MaterialTheme.colorScheme.error)
                            }
                            TextButton(onClick = {
                                if (hasContactsPermission) showSplitDialog = true
                                else contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }) { Text(tr("Edit")) }
                        }
                    }

                    if (splitEntries.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                if (hasContactsPermission) showSplitDialog = true
                                else contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Split with contacts"))
                        }
                    } else {
                        Spacer(Modifier.height(10.dp))
                        val yourShare = if (splitEntries.isNotEmpty()) transaction.amountPaise / (splitEntries.size + 1) else 0L
                        // Your own share row
                        SplitPersonRow(name = tr("You (your share)"), amountPaise = yourShare)
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        splitEntries.forEach { entry ->
                            SplitPersonRow(
                                name = entry.name,
                                amountPaise = entry.amountPaise,
                                settled = entry.settled,
                                onToggleSettled = { viewModel.setSplitSettled(transaction, entry.name, !entry.settled) }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            tr("Total: ₹%1\$s split among %2\$s people", formatMoney(transaction.amountPaise), splitEntries.size + 1),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // ── Receipt ──────────────────────────────────────────────────────
            ReceiptCard(transaction = transaction, viewModel = viewModel)

            // ── Other Info (Ref ID + SMS) ─────────────────────────────────────
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.appear().fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(6.dp))
                        Text(tr("Other info"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(14.dp))
                    if (transaction.refId != null) {
                        Text(tr("UPI Ref No"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(transaction.refId, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(12.dp))
                    }
                    if (transaction.rawBody != null) {
                        Text("SMS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(2.dp))
                        Text(transaction.rawBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                    } else if (transaction.refId == null) {
                        Text(tr("No additional info available."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            Spacer(Modifier.height(32.dp))
        }
    }

    // ── Category Dialog ─────────────────────────────────────────────────────
    if (showCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            title = { Text(tr("Change Category")) },
            text = {
                com.smartspend.ai.ui.dialogs.CategoryDropdown(
                    selected = transaction.category,
                    selectedCustom = transaction.customCategory,
                    isCredit = isCredit,
                    onSelect = { cat, custom, type -> viewModel.changeCategory(transaction.id, cat, custom, type); showCategoryDialog = false }
                )
            },
            confirmButton = { TextButton(onClick = { showCategoryDialog = false }) { Text(tr("Cancel")) } }
        )
    }

    // ── Split Dialog ─────────────────────────────────────────────────────────
    if (showSplitDialog) {
        val uiState by viewModel.uiState.collectAsState()
        SplitDialog(
            totalAmountPaise = transaction.amountPaise,
            existingSplits = splitEntries,
            allTransactions = uiState.transactions,
            context = context,
            onSave = { entries ->
                // Keep the "settled" flag of people who were already in the split
                val settledNames = splitEntries.filter { it.settled }.map { it.name }.toSet()
                val merged = entries.map { it.copy(settled = it.name in settledNames) }
                viewModel.saveSplitInfo(transaction.id, com.smartspend.ai.data.encodeSplitInfo(merged))
                showSplitDialog = false
            },
            onDismiss = { showSplitDialog = false }
        )
    }
}

@Composable
private fun SplitPersonRow(name: String, amountPaise: Long, settled: Boolean? = null, onToggleSettled: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.smartspend.ai.ui.components.PersonAvatar(name, 32.dp)
        Spacer(Modifier.width(10.dp))
        Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            "₹${formatMoney(amountPaise)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (settled == true) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
            textDecoration = if (settled == true) androidx.compose.ui.text.style.TextDecoration.LineThrough else null
        )
        if (settled != null && onToggleSettled != null) {
            Spacer(Modifier.width(6.dp))
            FilterChip(selected = settled, onClick = onToggleSettled, label = { Text(if (settled) tr("Settled") else tr("Settle")) })
        }
    }
}

private data class PhoneContact(val name: String, val number: String?)

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun SplitDialog(
    totalAmountPaise: Long,
    existingSplits: List<SplitEntry>,
    allTransactions: List<Transaction>,
    context: android.content.Context,
    onSave: (List<SplitEntry>) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val dark = com.smartspend.ai.ui.theme.isAppDark()
    val green = if (dark) Color(0xFF6EE7A8) else Color(0xFF15803D)
    var splitMode by remember {
        mutableStateOf(
            if (existingSplits.isNotEmpty() && existingSplits.map { it.amountPaise }.distinct().size > 1) SplitMode.BY_AMOUNT else SplitMode.EQUAL
        )
    }
    val selected = remember { mutableStateListOf<String>().also { it.addAll(existingSplits.map { e -> e.name }) } }
    val customAmounts = remember {
        mutableStateMapOf<String, String>().also { map ->
            existingSplits.forEach { map[it.name] = java.math.BigDecimal.valueOf(it.amountPaise, 2).stripTrailingZeros().toPlainString() }
        }
    }
    var query by remember { mutableStateOf("") }
    val hasContacts = remember {
        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_CONTACTS) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    // Phone contacts with their first number, loaded off the main thread
    var contacts by remember { mutableStateOf<List<PhoneContact>>(emptyList()) }
    LaunchedEffect(hasContacts) {
        if (!hasContacts) return@LaunchedEffect
        contacts = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val seen = LinkedHashMap<String, PhoneContact>()
            runCatching {
                context.contentResolver.query(
                    ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null, null, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC"
                )?.use { c ->
                    val n = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                    val p = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                    while (c.moveToNext()) {
                        val name = c.getString(n)?.trim().orEmpty()
                        if (name.isNotEmpty() && name !in seen) seen[name] = PhoneContact(name, c.getString(p))
                    }
                }
            }
            seen.values.toList()
        }
    }

    val knownGroups = remember(allTransactions) { com.smartspend.ai.domain.SplitGroups.build(allTransactions) }
    val recentGroups = remember(knownGroups) { knownGroups.sortedByDescending { it.lastAt }.take(6) }
    // People you've split with before, most frequent first
    val frequent = remember(knownGroups) {
        knownGroups.flatMap { g -> g.names.map { it to g.transactions.size } }
            .groupBy({ com.smartspend.ai.domain.SplitGroups.norm(it.first) }, { it })
            .map { (_, v) -> v.first().first to v.sumOf { it.second } }
            .sortedByDescending { it.second }.map { it.first }.take(8)
    }
    fun isSelected(name: String) = selected.any { com.smartspend.ai.domain.SplitGroups.norm(it) == com.smartspend.ai.domain.SplitGroups.norm(name) }
    fun toggle(name: String) {
        val hit = selected.firstOrNull { com.smartspend.ai.domain.SplitGroups.norm(it) == com.smartspend.ai.domain.SplitGroups.norm(name) }
        if (hit != null) { selected.remove(hit); customAmounts.remove(hit) } else selected.add(name.trim())
    }

    val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    val digits = query.filter { it.isDigit() }
    val matches = remember(query, contacts) {
        if (tokens.isEmpty()) contacts
        else contacts.filter { c ->
            val n = c.name.lowercase()
            tokens.all { n.contains(it) } || (digits.length >= 3 && c.number?.filter { it.isDigit() }?.contains(digits) == true)
        }.sortedBy { c ->
            val n = c.name.lowercase(); val q = query.trim().lowercase()
            when { n == q -> 0; n.startsWith(q) -> 1; n.split(" ").any { it.startsWith(q) } -> 2; else -> 3 }
        }
    }
    val frequentShown = if (tokens.isEmpty()) frequent else frequent.filter { f -> tokens.all { f.lowercase().contains(it) } }
    val numberOf = remember(contacts) { contacts.associate { com.smartspend.ai.domain.SplitGroups.norm(it.name) to it.number } }

    // Money
    val people = selected.size + 1
    val equalShare = totalAmountPaise / people
    fun paiseOf(s: String?): Long = runCatching { java.math.BigDecimal(s!!.trim()).movePointRight(2).toLong() }.getOrDefault(0L)
    val othersTotal = if (splitMode == SplitMode.EQUAL) equalShare * selected.size else selected.sumOf { paiseOf(customAmounts[it]) }
    val yourShare = totalAmountPaise - othersTotal
    val over = yourShare < 0
    val canSave = selected.isNotEmpty() && !over && (splitMode == SplitMode.EQUAL || selected.all { paiseOf(customAmounts[it]) > 0 })

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = if (dark) Color(0xFF14151A) else Color(0xFFF7F6F4),
        // Custom sheet colour: say which text colour goes on it, or names fall back to dark text
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.outline) },
    ) {
        Column(Modifier.fillMaxHeight(0.94f).imePadding()) {
            // ── Header ───────────────────────────────────────────────
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(tr("SPLIT"), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("₹" + formatMoney(totalAmountPaise), fontSize = 36.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f))
                    // Equal / Custom pill
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)).padding(3.dp)
                    ) {
                        listOf(SplitMode.EQUAL to tr("Equal"), SplitMode.BY_AMOUNT to tr("Custom")).forEach { (m, label) ->
                            val on = splitMode == m
                            Box(
                                Modifier.clip(RoundedCornerShape(50))
                                    .background(if (on) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                                    .selectable(on, role = androidx.compose.ui.semantics.Role.RadioButton) {
                                        if (m == SplitMode.BY_AMOUNT && splitMode == SplitMode.EQUAL) {
                                            // Start custom amounts from the equal split
                                            selected.forEach { n -> if (customAmounts[n].isNullOrBlank()) customAmounts[n] = java.math.BigDecimal.valueOf(equalShare, 2).stripTrailingZeros().toPlainString() }
                                        }
                                        splitMode = m
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            ) {
                                Text(label, style = MaterialTheme.typography.labelLarge,
                                    color = if (on) MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 1f).let { if (dark) Color(0xFF111114) else Color.White } else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            // ── Who's in ─────────────────────────────────────────────
            Spacer(Modifier.height(14.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "__you") {
                    Bubble(name = tr("You"), avatarName = "You", amount = yourShare, over = over, onRemove = null)
                }
                items(selected.toList(), key = { it }) { name ->
                    Bubble(
                        name = name.substringBefore(' '), avatarName = name,
                        amount = if (splitMode == SplitMode.EQUAL) equalShare else paiseOf(customAmounts[name]),
                        over = false,
                        onRemove = { toggle(name) },
                        modifier = Modifier.animateItem()
                    )
                }
            }

            // Custom amounts editor
            androidx.compose.animation.AnimatedVisibility(splitMode == SplitMode.BY_AMOUNT && selected.isNotEmpty()) {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    selected.toList().forEach { name ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            com.smartspend.ai.ui.components.PersonAvatar(name, 28.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                            OutlinedTextField(
                                value = customAmounts[name] ?: "",
                                onValueChange = { v -> if (v.isEmpty() || v.matches(Regex("\\d{0,9}(\\.\\d{0,2})?"))) customAmounts[name] = v },
                                prefix = { Text("₹") },
                                singleLine = true,
                                shape = RoundedCornerShape(14.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End),
                                modifier = Modifier.width(130.dp)
                            )
                        }
                    }
                    if (over) Text(tr("That's ₹%1\$s more than the total", formatMoney(-yourShare)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }

            // Joining an existing group
            val key = com.smartspend.ai.domain.SplitGroups.keyOf(selected.toList())
            val match = knownGroups.firstOrNull { it.key == key }
            val earlier = match?.let { m -> m.transactions.size - if (existingSplits.isNotEmpty() && com.smartspend.ai.domain.SplitGroups.keyOf(existingSplits.map { it.name }) == key) 1 else 0 } ?: 0
            androidx.compose.animation.AnimatedVisibility(selected.isNotEmpty() && earlier > 0) {
                Row(
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Groups, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Adds to your group with %1\$s (%2\$s earlier splits)", match?.names?.joinToString(", ").orEmpty(), earlier),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }

            // ── Search ───────────────────────────────────────────────
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(tr("Search name or number")) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) ({ IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, tr("Clear")) } }) else null,
                singleLine = true,
                shape = RoundedCornerShape(50),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f),
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
            )

            // ── People list ──────────────────────────────────────────
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                if (query.isNotBlank() && matches.none { it.name.equals(query.trim(), true) } && frequentShown.none { it.equals(query.trim(), true) }) {
                    item(key = "__add") {
                        PersonRow(
                            title = tr("Add \"%1\$s\"", query.trim()), subtitle = tr("Not in your contacts"),
                            avatar = { Box(Modifier.size(42.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.PersonAdd, null, tint = MaterialTheme.colorScheme.primary) } },
                            checked = false,
                            onClick = { if (!isSelected(query)) selected.add(query.trim()); query = "" }
                        )
                    }
                }
                if (query.isBlank() && recentGroups.isNotEmpty()) {
                    item(key = "__groups_h") { SectionHeader(tr("Recent groups")) }
                    item(key = "__groups") {
                        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(recentGroups, key = { it.key }) { g ->
                                val on = key == g.key
                                Column(
                                    Modifier.width(132.dp).clip(RoundedCornerShape(18.dp))
                                        .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                        .border(1.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(18.dp))
                                        .clickable { selected.clear(); customAmounts.clear(); selected.addAll(g.names) }
                                        .padding(12.dp)
                                ) {
                                    Box(Modifier.height(30.dp)) {
                                        g.names.take(3).forEachIndexed { i, n ->
                                            com.smartspend.ai.ui.components.PersonAvatar(n, 30.dp, Modifier.padding(start = (18 * i).dp),
                                                ring = if (dark) Color(0xFF14151A) else Color(0xFFF7F6F4))
                                        }
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    Text(g.names.joinToString(", "), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                    Text(tr("%1\$s splits", g.transactions.size), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                if (frequentShown.isNotEmpty()) {
                    item(key = "__freq_h") { SectionHeader(tr("People you split with")) }
                    items(frequentShown, key = { "f_$it" }) { name ->
                        PersonRow(name, numberOf[com.smartspend.ai.domain.SplitGroups.norm(name)],
                            avatar = { com.smartspend.ai.ui.components.PersonAvatar(name, 42.dp) },
                            checked = isSelected(name), onClick = { toggle(name) })
                    }
                }
                if (!hasContacts) {
                    item(key = "__noperm") {
                        Text(tr("Contacts access is off, so type a name above to add someone."),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                } else {
                    val rest = matches.filter { c -> frequentShown.none { com.smartspend.ai.domain.SplitGroups.norm(it) == com.smartspend.ai.domain.SplitGroups.norm(c.name) } }
                    var lastLetter: Char? = null
                    rest.take(400).forEach { c ->
                        val letter = c.name.first().uppercaseChar().let { if (it.isLetter()) it else '#' }
                        if (query.isBlank() && letter != lastLetter) {
                            lastLetter = letter
                            stickyHeader(key = "h_$letter") { SectionHeader(letter.toString(), solid = true) }
                        }
                        item(key = "c_" + c.name) {
                            PersonRow(c.name, c.number, avatar = { com.smartspend.ai.ui.components.PersonAvatar(c.name, 42.dp) },
                                checked = isSelected(c.name), onClick = { toggle(c.name) })
                        }
                    }
                }
            }

            // ── Save bar ─────────────────────────────────────────────
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        when {
                            selected.isEmpty() -> tr("Pick who you split with")
                            splitMode == SplitMode.EQUAL -> tr("%1\$s people · ₹%2\$s each", people, formatMoney(equalShare))
                            else -> tr("%1\$s people · custom", people)
                        },
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
                    )
                    if (selected.isNotEmpty()) Text(
                        tr("They owe you ₹%1\$s", formatMoney(othersTotal.coerceAtLeast(0))),
                        style = MaterialTheme.typography.bodySmall, color = green
                    )
                }
                Button(
                    enabled = canSave,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = 26.dp, vertical = 14.dp),
                    onClick = {
                        val entries = if (splitMode == SplitMode.EQUAL) selected.map { SplitEntry(it, equalShare) }
                                      else selected.map { SplitEntry(it, paiseOf(customAmounts[it])) }
                        onSave(entries)
                    }
                ) { Text(tr("Save split"), fontWeight = FontWeight.SemiBold) }
            }
        }
    }
}

@Composable
private fun Bubble(name: String, avatarName: String, amount: Long, over: Boolean, onRemove: (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier.width(64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            com.smartspend.ai.ui.components.PersonAvatar(avatarName, 52.dp)
            if (onRemove != null) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-2).dp).size(20.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface)
                        .clickable(onClickLabel = tr("Remove %1\$s", name), onClick = onRemove),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Default.Close, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.surfaceContainerLowest) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        Text("₹" + formatMoney(kotlin.math.abs(animatedPaise(amount, 400))), style = MaterialTheme.typography.labelSmall,
            color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionHeader(text: String, solid: Boolean = false) {
    val dark = com.smartspend.ai.ui.theme.isAppDark()
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelSmall, letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth()
            .then(if (solid) Modifier.background(if (dark) Color(0xFF14151A) else Color(0xFFF7F6F4)) else Modifier)
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)
    )
}

@Composable
private fun PersonRow(title: String, subtitle: String?, avatar: @Composable () -> Unit, checked: Boolean, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent, label = "rowBg")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp)).background(bg)
            .toggleable(checked, role = androidx.compose.ui.semantics.Role.Checkbox, onValueChange = { onClick() })
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        avatar()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Tick circle
        Box(
            Modifier.size(24.dp).clip(CircleShape)
                .background(if (checked) MaterialTheme.colorScheme.primary else Color.Transparent)
                .border(1.5.dp, if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (checked) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

enum class SplitMode { EQUAL, BY_AMOUNT }


@Composable
private fun ReceiptCard(transaction: Transaction, viewModel: SpendViewModel) {
    val context = LocalContext.current
    var showFull by remember { mutableStateOf(false) }
    val bitmap by produceState<android.graphics.Bitmap?>(null, transaction.receiptPath) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.smartspend.ai.utils.ReceiptStore.loadThumbnail(context, transaction.receiptPath)
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.attachReceipt(transaction.id, it) }
    }
    // Camera writes into a cache file exposed through the app's FileProvider
    val cameraFile = remember { java.io.File(java.io.File(context.cacheDir, "exports").apply { mkdirs() }, "camera_receipt.jpg") }
    val cameraUri = remember {
        androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".fileprovider", cameraFile)
    }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) viewModel.attachReceipt(transaction.id, cameraUri)
    }

    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.appear().fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Receipt, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(tr("Receipt"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (transaction.receiptPath != null) {
                    TextButton(onClick = { viewModel.removeReceipt(transaction) }) { Text(tr("Remove"), color = MaterialTheme.colorScheme.error) }
                }
            }
            val bmp = bitmap
            if (bmp != null) {
                Spacer(Modifier.height(8.dp))
                androidx.compose.foundation.Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = tr("Receipt photo"),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Open full receipt")) { showFull = true }
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { takePhoto.launch(cameraUri) }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.PhotoCamera, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp)); Text(tr("Camera"))
                }
                OutlinedButton(
                    onClick = { pickPhoto.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp)); Text(tr("Gallery"))
                }
            }
        }
    }

    val full = bitmap
    if (showFull && full != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showFull = false }) {
            androidx.compose.foundation.Image(
                bitmap = full.asImageBitmap(),
                contentDescription = tr("Receipt photo"),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = tr("Close")) { showFull = false }
            )
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransferAndModeCard(transaction: com.smartspend.ai.data.Transaction, viewModel: SpendViewModel) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(tr("Transfer between my own money"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        when {
                            transaction.isTransfer && transaction.transferManual -> tr("Marked by you. Not counted as spending or income.")
                            transaction.isTransfer -> tr("Detected automatically (own account, card bill or ATM). Not counted as spending or income.")
                            else -> tr("Turn on for moves between your own accounts, card bill payments or ATM withdrawals.")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = transaction.isTransfer, onCheckedChange = { viewModel.setTransfer(transaction.id, it) })
            }
            Text(tr("Paid with"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                com.smartspend.ai.data.PaymentMode.entries.forEach { m ->
                    FilterChip(
                        selected = transaction.paymentMode == m,
                        onClick = { viewModel.setPaymentMode(transaction.id, if (transaction.paymentMode == m) null else m) },
                        label = { Text(m.label) }
                    )
                }
            }
        }
    }
}

/** Links from one transaction to related things: the merchant's page, its refund or purchase, and its tax section. */
@Composable
private fun TransactionLinks(transaction: Transaction, viewModel: SpendViewModel) {
    val all = viewModel.uiState.collectAsState().value.transactions
    val links = remember(all) { com.smartspend.ai.domain.RefundLinker.link(all) }
    val byId = remember(all) { all.associateBy { it.id } }
    val refundOf = links[transaction.id]?.let { byId[it] }
    val refunds = remember(links, transaction.id) { links.filterValues { it == transaction.id }.keys.mapNotNull { byId[it] } }
    val tax = remember(transaction) { com.smartspend.ai.domain.TaxHelper.sectionOf(transaction) }
    val visits = remember(all, transaction.merchant) {
        transaction.merchant?.let { m -> all.count { it.merchant.equals(m, ignoreCase = true) } } ?: 0
    }
    if (transaction.merchant == null && refundOf == null && refunds.isEmpty() && tax == null) return
    Card(
        border = com.smartspend.ai.ui.theme.glassBorder(), shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.padding(vertical = 6.dp)) {
            transaction.merchant?.let { m ->
                LinkRow(
                    emoji = "🏪",
                    text = if (visits > 1) tr("All %1\$s payments at %2\$s", visits, m) else tr("More about %1\$s", m),
                    onClick = { viewModel.openMerchantFrom(transaction) }
                )
            }
            refundOf?.let { p ->
                LinkRow("↩️", tr("Refund for %1\$s on %2\$s (₹%3\$s)", p.merchant ?: p.category.label(), com.smartspend.ai.ui.components.formatShortDate(p.occurredAt), formatMoney(p.amountPaise))) {
                    viewModel.selectTransaction(p)
                }
            }
            if (refunds.isNotEmpty()) {
                val back = refunds.sumOf { it.amountPaise }
                LinkRow("↩️", if (back >= transaction.amountPaise) tr("Fully refunded (₹%1\$s)", formatMoney(back)) else tr("₹%1\$s refunded so far", formatMoney(back))) {
                    viewModel.selectTransaction(refunds.first())
                }
            }
            tax?.let { LinkRow("🧾", tr("Counts for tax: section %1\$s", it.code)) { viewModel.openPage(com.smartspend.ai.ui.model.Page.Tax) } }
        }
    }
}

@Composable
private fun LinkRow(emoji: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(emoji)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
