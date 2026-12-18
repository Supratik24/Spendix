package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.CalendarMonth
import kotlinx.coroutines.launch
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    transactions: List<com.smartspend.ai.data.Transaction> = emptyList(),
    userName: String?,
    userEmail: String?,
    isDarkMode: Boolean?,
    onToggleTheme: () -> Unit,
    onNameChanged: (String) -> Unit = {},
    onRescanSms: () -> Unit = {},
    cycleStartDay: Int = 1,
    onCycleStartDayChanged: (Int) -> Unit = {},
    onRenameCustomCategory: (String, String) -> Unit = { _, _ -> },
    onDeleteCustomCategory: (String) -> Unit = {},
    onRenameTag: (String, String) -> Unit = { _, _ -> },
    onDeleteTag: (String) -> Unit = {},
    onTransactionClick: (com.smartspend.ai.data.Transaction) -> Unit = {},
    includeCreditCardInExpenses: Boolean = false,
    onIncludeCreditCardChanged: (Boolean) -> Unit = {},
    onBack: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showEditNameDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showPreferencesScreen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showWeeklySummaryScreen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    var showExportDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showAboutScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showImportScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE) }
    var showAutoBackup by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var autoBackupFolder by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(com.smartspend.ai.work.AutoBackupWorker.folderName(context)) }
    val folderLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree()
    ) { tree ->
        if (tree != null) {
            runCatching { com.smartspend.ai.work.AutoBackupWorker.enable(context, tree) }
                .onSuccess {
                    autoBackupFolder = com.smartspend.ai.work.AutoBackupWorker.folderName(context)
                    android.widget.Toast.makeText(context, tr("Weekly backup on. Making the first one now."), android.widget.Toast.LENGTH_LONG).show()
                }
                .onFailure { android.widget.Toast.makeText(context, tr("Couldn't use that folder: %1\$s", it.message), android.widget.Toast.LENGTH_LONG).show() }
        }
    }
    var appLockEnabled by remember { mutableStateOf(com.smartspend.ai.security.AppLock.isEnabled(context)) }
    var budgetAlertsEnabled by remember { mutableStateOf(prefs.getBoolean("enable_budget_alerts", true)) }
    var billRemindersEnabled by remember { mutableStateOf(prefs.getBoolean("enable_bill_reminders", true)) }
    var showCycleDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var cashReminderEnabled by remember { mutableStateOf(prefs.getBoolean(com.smartspend.ai.work.CashReminderWorker.PREF_ENABLED, false)) }
    var cashReminderHour by remember { mutableStateOf(prefs.getInt(com.smartspend.ai.work.CashReminderWorker.PREF_HOUR, 21)) }
    var showHourPicker by remember { mutableStateOf(false) }
    fun saveCashReminder(enabled: Boolean, hour: Int) {
        cashReminderEnabled = enabled; cashReminderHour = hour
        prefs.edit().putBoolean(com.smartspend.ai.work.CashReminderWorker.PREF_ENABLED, enabled)
            .putInt(com.smartspend.ai.work.CashReminderWorker.PREF_HOUR, hour).apply()
        com.smartspend.ai.work.CashReminderWorker.schedule(context)
    }
    var showAiDialog by remember { mutableStateOf(false) }
    var aiEnabled by remember { mutableStateOf(com.smartspend.ai.ai.SpendixAi.isEnabled(context)) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }

    fun toast(msg: String) = android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()

    val backupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            busyMessage = tr("Creating backup…")
            val result = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.smartspend.ai.utils.BackupManager.export(context, uri) } }
            busyMessage = null
            toast(result.fold({ tr("Backup saved (%1\$s transactions)", it) }, { tr("Backup failed: %1\$s", it.message) }))
        }
    }
    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> pendingRestore = uri }

    fun toggleAppLock() {
        val activity = context as? androidx.fragment.app.FragmentActivity ?: return
        if (!appLockEnabled) {
            val reason = com.smartspend.ai.security.AppLock.unavailableReason(context)
            if (reason != null) { toast(reason); return }
        }
        // Confirm with the lock itself before switching it on or off
        com.smartspend.ai.security.AppLock.authenticate(activity, title = if (appLockEnabled) tr("Turn off app lock") else tr("Turn on app lock"), onSuccess = {
            appLockEnabled = !appLockEnabled
            com.smartspend.ai.security.AppLock.setEnabled(context, appLockEnabled)
        })
    }

    var notificationsEnabled by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(
            context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
                .getBoolean("enable_notifications", true)
        )
    }

    if (showPreferencesScreen) {
        PreferencesScreen(
            onBack = { showPreferencesScreen = false },
            onRescanSms = onRescanSms,
            onRenameCustomCategory = onRenameCustomCategory,
            onDeleteCustomCategory = onDeleteCustomCategory,
            onRenameTag = onRenameTag,
            onDeleteTag = onDeleteTag,
            includeCreditCardInExpenses = includeCreditCardInExpenses,
            onIncludeCreditCardChanged = onIncludeCreditCardChanged
        )
        return
    }

    if (showWeeklySummaryScreen) {
        WeeklySummaryScreen(
            transactions = transactions,
            onBack = { showWeeklySummaryScreen = false },
            onTransactionClick = onTransactionClick
        )
        return
    }

    if (showExportDialog) {
        ExportStatementDialog(
            transactions = transactions,
            onDismiss = { showExportDialog = false }
        )
        return
    }

    if (showAboutScreen) {
        AboutScreen(onBack = { showAboutScreen = false })
        return
    }

    if (showImportScreen) {
        StatementImportScreen(onBack = { showImportScreen = false })
        return
    }
    
    if (showEditNameDialog) {
        var tempName by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(userName ?: "") }
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text(tr("Edit Name")) },
            text = {
                OutlinedTextField(
                    value = tempName,
                    onValueChange = { tempName = it },
                    singleLine = true,
                    label = { Text(tr("Name")) }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onNameChanged(tempName)
                    showEditNameDialog = false
                }) { Text(tr("Save")) }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) { Text(tr("Cancel")) }
            }
        )
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(tr("Restore backup?")) },
            text = { Text(tr("Transactions, budgets, goals and settings from the backup are added to what's already here. Transactions you already have are skipped, nothing is deleted.")) },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        busyMessage = tr("Restoring…")
                        val result = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.smartspend.ai.utils.BackupManager.restore(context, uri) } }
                        busyMessage = null
                        toast(result.fold(
                            { tr("Restored %1\$s transactions (%2\$s already here), %3\$s budgets, %4\$s goals", it.transactionsAdded, it.transactionsSkipped, it.budgets, it.goals) },
                            { tr("Restore failed: %1\$s", it.message) }
                        ))
                    }
                }) { Text(tr("Restore")) }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text(tr("Cancel")) } }
        )
    }
    busyMessage?.let { msg ->
        AlertDialog(onDismissRequest = {}, confirmButton = {}, text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp)); Spacer(Modifier.width(16.dp)); Text(msg)
            }
        })
    }
    if (showAiDialog) {
        var key by remember { mutableStateOf(com.smartspend.ai.ai.SpendixAi.apiKey(context) ?: "") }
        AlertDialog(
            onDismissRequest = { showAiDialog = false },
            title = { Text(tr("AI assistant (Claude)")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        tr("Optional. Paste a Claude API key from console.anthropic.com to get real AI answers in Analytics. ") +
                            tr("Only summary numbers (monthly totals, category totals, budgets, subscriptions) are sent, never your SMS, account numbers or notes. ") +
                            tr("Usage is billed to your API key."),
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = key, onValueChange = { key = it }, singleLine = true, label = { Text(tr("API key")) },
                        visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    com.smartspend.ai.ai.SpendixAi.setApiKey(context, key)
                    aiEnabled = com.smartspend.ai.ai.SpendixAi.isEnabled(context)
                    showAiDialog = false
                }) { Text(tr("Save")) }
            },
            dismissButton = {
                Row {
                    if (aiEnabled) TextButton(onClick = {
                        com.smartspend.ai.ai.SpendixAi.setApiKey(context, null); aiEnabled = false; showAiDialog = false
                    }) { Text(tr("Turn off"), color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { showAiDialog = false }) { Text(tr("Cancel")) }
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(tr("Account"), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr("Back"))
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Profile Card
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = tr("Edit name")) { showEditNameDialog = true }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = userName ?: tr("User"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = tr("Edit Name"),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2. Contact Info Card
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Email,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = userEmail ?: tr("No email provided"),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Expense Tracking Section
            Text(
                text = tr("Expense tracking"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Settings,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Preferences"),
                        onClick = { showPreferencesScreen = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.BarChart,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Weekly summary"),
                        onClick = { showWeeklySummaryScreen = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.PictureAsPdf,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Export statement"),
                        onClick = { showExportDialog = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            
            Spacer(modifier = Modifier.height(8.dp))

            // Notifications Section
            Text(
                text = tr("Notifications"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Notifications,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Transaction Alerts"),
                        trailing = {
                            Switch(
                                checked = notificationsEnabled,
                                onCheckedChange = {
                                    notificationsEnabled = it
                                    context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
                                        .edit().putBoolean("enable_notifications", it).apply()
                                }
                            )
                        },
                        onClick = {
                            notificationsEnabled = !notificationsEnabled
                            context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)
                                .edit().putBoolean("enable_notifications", notificationsEnabled).apply()
                        }
                    )
                }
            }

            // Budget & bill alerts
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Savings, iconTint = MaterialTheme.colorScheme.primary, text = tr("Budget alerts (80% / 100%)"),
                        trailing = { Switch(checked = budgetAlertsEnabled, onCheckedChange = { budgetAlertsEnabled = it; prefs.edit().putBoolean("enable_budget_alerts", it).apply() }) },
                        onClick = { budgetAlertsEnabled = !budgetAlertsEnabled; prefs.edit().putBoolean("enable_budget_alerts", budgetAlertsEnabled).apply() }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.AutoMirrored.Rounded.EventNote, iconTint = MaterialTheme.colorScheme.primary, text = tr("Bill & subscription reminders"),
                        trailing = { Switch(checked = billRemindersEnabled, onCheckedChange = { billRemindersEnabled = it; prefs.edit().putBoolean("enable_bill_reminders", it).apply() }) },
                        onClick = { billRemindersEnabled = !billRemindersEnabled; prefs.edit().putBoolean("enable_bill_reminders", billRemindersEnabled).apply() }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.Notifications, iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Evening reminder to log cash"),
                        trailing = { Switch(checked = cashReminderEnabled, onCheckedChange = { saveCashReminder(it, cashReminderHour) }) },
                        onClick = { saveCashReminder(!cashReminderEnabled, cashReminderHour) }
                    )
                    if (cashReminderEnabled) {
                        TextButton(onClick = { showHourPicker = true }, modifier = Modifier.padding(start = 52.dp)) {
                            Text(tr("Every day at %1\$s · skipped if you've already added something", java.time.LocalTime.of(cashReminderHour, 0).format(java.time.format.DateTimeFormatter.ofPattern("h a"))))
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.Translate, iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Language"),
                        trailing = {
                            Text(
                                com.smartspend.ai.i18n.L10n.languages.firstOrNull { it.code == com.smartspend.ai.i18n.L10n.language }?.nativeName ?: "English",
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        onClick = { showLanguageDialog = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.CalendarMonth, iconTint = MaterialTheme.colorScheme.primary,
                        text = tr("Month starts on"),
                        trailing = { Text(if (cycleStartDay == 1) tr("1st (calendar)") else ordinal(cycleStartDay), color = MaterialTheme.colorScheme.primary) },
                        onClick = { showCycleDialog = true }
                    )
                }
            }

            // Security & data
            Text(
                text = tr("Security & data"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Fingerprint, iconTint = MaterialTheme.colorScheme.primary, text = tr("App lock (fingerprint / PIN)"),
                        trailing = { Switch(checked = appLockEnabled, onCheckedChange = { toggleAppLock() }) },
                        onClick = { toggleAppLock() }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.CloudUpload, iconTint = MaterialTheme.colorScheme.primary, text = tr("Back up data"),
                        onClick = { backupLauncher.launch("spendix-backup-${java.time.LocalDate.now()}.json") }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.Backup, iconTint = MaterialTheme.colorScheme.primary,
                        text = if (autoBackupFolder != null) tr("Weekly backup: on (%1\$s)", autoBackupFolder) else tr("Weekly automatic backup"),
                        onClick = { if (autoBackupFolder == null) folderLauncher.launch(null) else showAutoBackup = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.UploadFile, iconTint = MaterialTheme.colorScheme.primary, text = tr("Import bank statement (CSV / PDF)"),
                        onClick = { showImportScreen = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.CloudDownload, iconTint = MaterialTheme.colorScheme.primary, text = tr("Restore from backup"),
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.AutoAwesome, iconTint = MaterialTheme.colorScheme.primary,
                        text = if (aiEnabled) tr("AI assistant: Claude (on)") else tr("AI assistant: set up Claude"),
                        onClick = { showAiDialog = true }
                    )
                }
            }
            Text(
                tr("Tip: for a copy off your phone, pick Google Drive when saving a backup by hand. For the weekly backup, choose a folder that your cloud app (e.g. Drive, OneDrive, Dropbox) syncs, if it offers one in the folder picker."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            // 4. General Section
            Text(
                text = tr("General"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
                modifier = Modifier.appear().fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column {
                    AccountMenuRow(
                        icon = if (isDarkMode == true) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        iconTint = MaterialTheme.colorScheme.onSurface,
                        text = tr("Theme"),
                        trailing = {
                            Switch(
                                checked = isDarkMode == true,
                                onCheckedChange = { onToggleTheme() }
                            )
                        },
                        onClick = onToggleTheme
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        iconTint = MaterialTheme.colorScheme.error,
                        text = tr("Logout"),
                        textColor = MaterialTheme.colorScheme.error,
                        onClick = onLogout
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.Info,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = tr("About Spendix"),
                        onClick = { showAboutScreen = true }
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    if (showAutoBackup) {
        val last = prefs.getLong(com.smartspend.ai.work.AutoBackupWorker.PREF_LAST, 0L)
        val err = prefs.getString(com.smartspend.ai.work.AutoBackupWorker.PREF_ERROR, null)
        AlertDialog(
            onDismissRequest = { showAutoBackup = false },
            title = { Text(tr("Weekly automatic backup")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(tr("Folder: %1\$s", autoBackupFolder ?: "-"))
                    Text(
                        if (last > 0) tr("Last backup: ") + java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault())
                            .format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a"))
                        else tr("No backup yet"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    err?.let { Text(tr("Last attempt failed: %1\$s", it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    Text(
                        tr("A new backup is saved every week and the newest %1\$s are kept. Restore one any time with \"Restore from backup\".", com.smartspend.ai.work.AutoBackupWorker.KEEP),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row {
                        TextButton(onClick = {
                            com.smartspend.ai.work.AutoBackupWorker.backUpNow(context)
                            android.widget.Toast.makeText(context, tr("Backing up…"), android.widget.Toast.LENGTH_SHORT).show()
                            showAutoBackup = false
                        }) { Text(tr("Back up now")) }
                        TextButton(onClick = { showAutoBackup = false; folderLauncher.launch(null) }) { Text(tr("Change folder")) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAutoBackup = false }) { Text(tr("Close")) } },
            dismissButton = {
                TextButton(onClick = {
                    com.smartspend.ai.work.AutoBackupWorker.disable(context)
                    autoBackupFolder = null
                    showAutoBackup = false
                }) { Text(tr("Turn off")) }
            }
        )
    }

    if (showLanguageDialog) {
        val saved = com.smartspend.ai.i18n.L10n.savedChoice(context)
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(tr("Language")) },
            text = {
                Column {
                    val options: List<Pair<String?, String>> = listOf<Pair<String?, String>>(null to tr("Phone's language")) +
                        com.smartspend.ai.i18n.L10n.languages.map { it.code to (if (it.code == "en") it.nativeName else "${it.nativeName} (${it.englishName})") }
                    options.forEach { (code, name) ->
                        Row(
                            Modifier.fillMaxWidth().clickable {
                                showLanguageDialog = false
                                com.smartspend.ai.i18n.L10n.setLanguage(context, code)
                                (context as? android.app.Activity)?.recreate()
                            }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = saved == code, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(name)
                        }
                    }
                    Text(
                        tr("Bank SMS and statements are read the same in every language."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            },
            confirmButton = { TextButton(onClick = { showLanguageDialog = false }) { Text(tr("Close")) } }
        )
    }

    if (showHourPicker) {
        AlertDialog(
            onDismissRequest = { showHourPicker = false },
            title = { Text(tr("Remind me at")) },
            text = {
                Column {
                    listOf(18, 19, 20, 21, 22, 23).forEach { h ->
                        Row(
                            Modifier.fillMaxWidth().clickable { saveCashReminder(true, h); showHourPicker = false }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = h == cashReminderHour, onClick = { saveCashReminder(true, h); showHourPicker = false })
                            Text(java.time.LocalTime.of(h, 0).format(java.time.format.DateTimeFormatter.ofPattern("h:mm a")))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHourPicker = false }) { Text(tr("Close")) } }
        )
    }

    if (showCycleDialog) {
        var day by remember { mutableStateOf(cycleStartDay) }
        AlertDialog(
            onDismissRequest = { showCycleDialog = false },
            title = { Text(tr("Month starts on")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        tr("Set this to your salary day to track spending from one payday to the next. Budgets, charts and totals all follow it."),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(if (day == 1) tr("1st (calendar month)") else tr("%1\$s of each month", ordinal(day)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Slider(value = day.toFloat(), onValueChange = { day = it.toInt() }, valueRange = 1f..28f, steps = 26)
                    if (day != 1) {
                        val start = java.time.YearMonth.now().atDay(day)
                        val f = java.time.format.DateTimeFormatter.ofPattern("d MMM")
                        Text(
                            tr("Example: %1\$s – %2\$s", start.format(f), start.plusMonths(1).minusDays(1).format(f)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCycleDialog = false; onCycleStartDayChanged(day) }) { Text(tr("Save")) } },
            dismissButton = { TextButton(onClick = { showCycleDialog = false }) { Text(tr("Cancel")) } }
        )
    }
}

@Composable
fun AccountMenuRow(
    icon: ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    text: String,
    textColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor,
            modifier = Modifier.weight(1f)
        )
        if (trailing != null) {
            trailing()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}




private fun ordinal(n: Int): String = n.toString() + when {
    n % 100 in 11..13 -> "th"
    n % 10 == 1 -> "st"
    n % 10 == 2 -> "nd"
    n % 10 == 3 -> "rd"
    else -> "th"
}
