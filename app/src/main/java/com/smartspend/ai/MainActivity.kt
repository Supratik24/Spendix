package com.smartspend.ai

import com.smartspend.ai.i18n.tr

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.ExistingPeriodicWorkPolicy
import java.util.concurrent.TimeUnit
import com.smartspend.ai.work.WeeklySummaryWorker

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.smartspend.ai.data.SmartSpendDatabase
import com.smartspend.ai.data.TransactionRepository
import com.smartspend.ai.ui.screens.MainScreen
import com.smartspend.ai.ui.screens.DashboardScreen
import com.smartspend.ai.ui.theme.SmartSpendTheme
import com.smartspend.ai.ui.viewmodel.SpendViewModel
import android.app.NotificationManager
import android.app.NotificationChannel
import androidx.core.app.NotificationCompat
import android.os.Build

class MainActivity : androidx.fragment.app.FragmentActivity() {

    // App lock state
    private var isLocked by androidx.compose.runtime.mutableStateOf(false)
    private var lockMessage by androidx.compose.runtime.mutableStateOf<String?>(null)
    private var backgroundedAt = 0L
    /** Set when launched from the home-screen widget's "+ Add" button. */
    private var openAddRequest by androidx.compose.runtime.mutableStateOf(false)

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_ADD, false)) openAddRequest = true
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) backgroundedAt = System.currentTimeMillis()
    }

    override fun onStart() {
        super.onStart()
        if (com.smartspend.ai.security.AppLock.isEnabled(this) && backgroundedAt > 0 &&
            System.currentTimeMillis() - backgroundedAt > com.smartspend.ai.security.AppLock.RELOCK_AFTER_MS
        ) isLocked = true
    }

    private fun unlock() {
        com.smartspend.ai.security.AppLock.authenticate(
            this,
            onSuccess = { isLocked = false; lockMessage = null },
            onFail = { lockMessage = it }
        )
    }

    companion object {
        const val EXTRA_OPEN_ADD = "open_add"
    }


    private val viewModel: SpendViewModel by viewModels {
        val repository = TransactionRepository.from(applicationContext)
        com.smartspend.ai.ui.viewmodel.SpendViewModel.factory(repository, getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE), applicationContext)
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.READ_SMS] == true) {
            viewModel.importSms(this)
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        com.smartspend.ai.i18n.L10n.init(this)
        super.onCreate(savedInstanceState)
        requestNotificationPermission()
        enableEdgeToEdge()
        isLocked = savedInstanceState?.getBoolean("locked") ?: com.smartspend.ai.security.AppLock.isEnabled(this)
        if (intent?.getBooleanExtra(EXTRA_OPEN_ADD, false) == true) openAddRequest = true
        com.smartspend.ai.work.DailyReminderWorker.schedule(this)
        com.smartspend.ai.work.CashReminderWorker.schedule(this)
        com.smartspend.ai.work.AutoBackupWorker.schedule(this)
        
        val weeklyWorkRequest = PeriodicWorkRequestBuilder<WeeklySummaryWorker>(7, TimeUnit.DAYS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "WeeklySummaryNotification",
            ExistingPeriodicWorkPolicy.KEEP,
            weeklyWorkRequest
        )

        val prefs = getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = state.isDarkMode ?: isSystemInDarkTheme()

            var showSplash by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            var isAuthenticated by androidx.compose.runtime.remember { 
                androidx.compose.runtime.mutableStateOf(prefs.getBoolean("is_authenticated", false)) 
            }
            var showAccountScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            var userName by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(prefs.getString("user_name", null)) }

            SmartSpendTheme(darkTheme = darkTheme) {
                if (isLocked && !showSplash) {
                    com.smartspend.ai.security.LockScreen(onUnlockRequest = ::unlock, message = lockMessage)
                } else if (showSplash) {
                    com.smartspend.ai.ui.screens.SplashScreen(
                        onSplashFinished = { showSplash = false }
                    )
                } else if (!isAuthenticated) {
                    com.smartspend.ai.ui.screens.LoginScreen(
                        onLoginSuccess = { email, name ->
                            prefs.edit()
                                .putBoolean("is_authenticated", true)
                                .putString("user_email", email)
                                .putString("user_name", name)
                                .apply()
                            userName = name
                            isAuthenticated = true

                            // Send Welcome Notification
                            val notificationManager = getSystemService(android.content.Context.NOTIFICATION_SERVICE) as NotificationManager
                            val channelId = "welcome_channel"
                            
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                val channel = NotificationChannel(
                                    channelId,
                                    tr("Welcome"),
                                    NotificationManager.IMPORTANCE_DEFAULT
                                )
                                notificationManager.createNotificationChannel(channel)
                            }

                            val notification = NotificationCompat.Builder(this@MainActivity, channelId)
                                .setSmallIcon(R.drawable.ic_notification_custom)
                                .setContentTitle(tr("Welcome to Spendix! 🎉"))
                                .setContentText(tr("Hi %1\$s, you're signed in successfully. Let's start tracking your expenses!", name ?: "User"))
                                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                                .setAutoCancel(true)
                                .build()

                            notificationManager.notify(1002, notification)
                        }
                    )
                } else if (state.selectedTransaction != null) {
                    com.smartspend.ai.ui.screens.TransactionDetailsScreen(
                        transaction = state.selectedTransaction!!,
                        viewModel = viewModel,
                        onBack = { viewModel.selectTransaction(null) }
                    )
                } else if (showAccountScreen) {
                    com.smartspend.ai.ui.screens.AccountScreen(
                        transactions = state.transactions,
                        userName = userName,
                        userEmail = prefs.getString("user_email", null),
                        isDarkMode = state.isDarkMode,
                        onToggleTheme = viewModel::toggleTheme,
                        onNameChanged = { newName ->
                            prefs.edit().putString("user_name", newName).apply()
                            userName = newName
                        },
                        onRescanSms = { 
                            android.widget.Toast.makeText(this@MainActivity, tr("Syncing transactions from SMS..."), android.widget.Toast.LENGTH_SHORT).show()
                            viewModel.importSms(this@MainActivity)
                        },
                        cycleStartDay = state.cycleStartDay,
                        onCycleStartDayChanged = viewModel::setCycleStartDay,
                        onBack = { showAccountScreen = false },
                        onLogout = {
                            prefs.edit().putBoolean("is_authenticated", false).apply()
                            isAuthenticated = false
                            showAccountScreen = false
                        }
                    )
                } else {
                    MainScreen(
                        state = state,
                        viewModel = viewModel,
                        onRequestSmsPermission = ::requestSmsAccess,
                        userName = userName,
                        onOpenAccount = { showAccountScreen = true },
                        openAddRequest = openAddRequest,
                        onAddRequestHandled = { openAddRequest = false }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("locked", isLocked)
    }

    private fun requestSmsAccess() {
        val permissions = mutableListOf(Manifest.permission.READ_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        requestPermissionLauncher.launch(permissions.toTypedArray())
    }
}
