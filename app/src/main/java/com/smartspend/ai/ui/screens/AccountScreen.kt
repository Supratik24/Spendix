package com.smartspend.ai.ui.screens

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
import androidx.compose.material.icons.rounded.EventNote
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.AutoAwesome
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
    onBack: () -> Unit,
    onLogout: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showEditNameDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showPreferencesScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showWeeklySummaryScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showExportDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showAboutScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE) }
    var appLockEnabled by remember { mutableStateOf(com.smartspend.ai.security.AppLock.isEnabled(context)) }
    var budgetAlertsEnabled by remember { mutableStateOf(prefs.getBoolean("enable_budget_alerts", true)) }
    var billRemindersEnabled by remember { mutableStateOf(prefs.getBoolean("enable_bill_reminders", true)) }
    var showAiDialog by remember { mutableStateOf(false) }
    var aiEnabled by remember { mutableStateOf(com.smartspend.ai.ai.SpendixAi.isEnabled(context)) }
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }

    fun toast(msg: String) = android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()

    val backupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) scope.launch {
            busyMessage = "Creating backup…"
            val result = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.smartspend.ai.utils.BackupManager.export(context, uri) } }
            busyMessage = null
            toast(result.fold({ "Backup saved ($it transactions)" }, { "Backup failed: ${it.message}" }))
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
        com.smartspend.ai.security.AppLock.authenticate(activity, title = if (appLockEnabled) "Turn off app lock" else "Turn on app lock", onSuccess = {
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
            onRescanSms = onRescanSms
        )
        return
    }

    if (showWeeklySummaryScreen) {
        WeeklySummaryScreen(
            transactions = transactions,
            onBack = { showWeeklySummaryScreen = false }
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
    
    if (showEditNameDialog) {
        var tempName by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(userName ?: "") }
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text("Edit Name") },
            text = {
                OutlinedTextField(
                    value = tempName,
                    onValueChange = { tempName = it },
                    singleLine = true,
                    label = { Text("Name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onNameChanged(tempName)
                    showEditNameDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showEditNameDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup?") },
            text = { Text("Transactions, budgets, goals and settings from the backup are added to what's already here. Transactions you already have are skipped, nothing is deleted.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        busyMessage = "Restoring…"
                        val result = runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.smartspend.ai.utils.BackupManager.restore(context, uri) } }
                        busyMessage = null
                        toast(result.fold(
                            { "Restored ${it.transactionsAdded} transactions (${it.transactionsSkipped} already here), ${it.budgets} budgets, ${it.goals} goals" },
                            { "Restore failed: ${it.message}" }
                        ))
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } }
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
            title = { Text("AI assistant (Claude)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Optional. Paste a Claude API key from console.anthropic.com to get real AI answers in Analytics. " +
                            "Only summary numbers (monthly totals, category totals, budgets, subscriptions) are sent, never your SMS, account numbers or notes. " +
                            "Usage is billed to your API key.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = key, onValueChange = { key = it }, singleLine = true, label = { Text("API key") },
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
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (aiEnabled) TextButton(onClick = {
                        com.smartspend.ai.ai.SpendixAi.setApiKey(context, null); aiEnabled = false; showAiDialog = false
                    }) { Text("Turn off", color = MaterialTheme.colorScheme.error) }
                    TextButton(onClick = { showAiDialog = false }) { Text("Cancel") }
                }
            }
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("Account", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showEditNameDialog = true }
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
                        text = userName ?: "User",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit Name",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 2. Contact Info Card
            Card(
                modifier = Modifier.fillMaxWidth(),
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
                        text = userEmail ?: "No email provided",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 3. Expense Tracking Section
            Text(
                text = "Expense tracking",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Settings,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = "Preferences",
                        onClick = { showPreferencesScreen = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.BarChart,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = "Weekly summary",
                        onClick = { showWeeklySummaryScreen = true }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.PictureAsPdf,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = "Export statement",
                        onClick = { showExportDialog = true }
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            
            Spacer(modifier = Modifier.height(8.dp))

            // Notifications Section
            Text(
                text = "Notifications",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Notifications,
                        iconTint = MaterialTheme.colorScheme.primary,
                        text = "Transaction Alerts",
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
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Savings, iconTint = MaterialTheme.colorScheme.primary, text = "Budget alerts (80% / 100%)",
                        trailing = { Switch(checked = budgetAlertsEnabled, onCheckedChange = { budgetAlertsEnabled = it; prefs.edit().putBoolean("enable_budget_alerts", it).apply() }) },
                        onClick = { budgetAlertsEnabled = !budgetAlertsEnabled; prefs.edit().putBoolean("enable_budget_alerts", budgetAlertsEnabled).apply() }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.EventNote, iconTint = MaterialTheme.colorScheme.primary, text = "Bill & subscription reminders",
                        trailing = { Switch(checked = billRemindersEnabled, onCheckedChange = { billRemindersEnabled = it; prefs.edit().putBoolean("enable_bill_reminders", it).apply() }) },
                        onClick = { billRemindersEnabled = !billRemindersEnabled; prefs.edit().putBoolean("enable_bill_reminders", billRemindersEnabled).apply() }
                    )
                }
            }

            // Security & data
            Text(
                text = "Security & data",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column {
                    AccountMenuRow(
                        icon = Icons.Rounded.Fingerprint, iconTint = MaterialTheme.colorScheme.primary, text = "App lock (fingerprint / PIN)",
                        trailing = { Switch(checked = appLockEnabled, onCheckedChange = { toggleAppLock() }) },
                        onClick = { toggleAppLock() }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.CloudUpload, iconTint = MaterialTheme.colorScheme.primary, text = "Back up data",
                        onClick = { backupLauncher.launch("spendix-backup-${java.time.LocalDate.now()}.json") }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.CloudDownload, iconTint = MaterialTheme.colorScheme.primary, text = "Restore from backup",
                        onClick = { restoreLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.AutoAwesome, iconTint = MaterialTheme.colorScheme.primary,
                        text = if (aiEnabled) "AI assistant: Claude (on)" else "AI assistant: set up Claude",
                        onClick = { showAiDialog = true }
                    )
                }
            }
            Text(
                "Tip: when saving a backup, pick Google Drive in the file picker to keep it safe off your phone.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            // 4. General Section
            Text(
                text = "General",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp)
            )
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                )
            ) {
                Column {
                    AccountMenuRow(
                        icon = if (isDarkMode == true) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        iconTint = MaterialTheme.colorScheme.onSurface,
                        text = "Theme",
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
                        text = "Logout",
                        textColor = MaterialTheme.colorScheme.error,
                        onClick = onLogout
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
                    AccountMenuRow(
                        icon = Icons.Rounded.Info,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        text = "About Spendix",
                        onClick = { showAboutScreen = true }
                    )
                }
            }
            
            Spacer(modifier = Modifier.height(24.dp))
        }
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


