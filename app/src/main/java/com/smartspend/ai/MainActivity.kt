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
        handleLaunchIntent(intent)
    }

    /** Widget "+", and the long-press app shortcuts "Add expense" and "Scan SMS". */
    private fun handleLaunchIntent(intent: android.content.Intent?) {
        if (intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_ADD, false) || intent.action == ACTION_ADD) openAddRequest = true
        if (intent.action == ACTION_SCAN) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (granted) {
                android.widget.Toast.makeText(this, tr("Syncing transactions from SMS..."), android.widget.Toast.LENGTH_SHORT).show()
                viewModel.importSms(this)
            } else requestSmsAccess()
        }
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
        const val ACTION_ADD = "com.smartspend.ai.action.ADD"
        const val ACTION_SCAN = "com.smartspend.ai.action.SCAN"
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
        // The app has its own dark mode; don't let the phone's forced dark mode recolour it
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.decorView.isForceDarkAllowed = false
        isLocked = savedInstanceState?.getBoolean("locked") ?: com.smartspend.ai.security.AppLock.isEnabled(this)
        handleLaunchIntent(intent)
        com.smartspend.ai.work.DailyReminderWorker.schedule(this)
        com.smartspend.ai.work.CashReminderWorker.schedule(this)
        com.smartspend.ai.work.AutoBackupWorker.schedule(this)
        com.smartspend.ai.work.MonthlyReportWorker.schedule(this)
        
        val weeklyWorkRequest = PeriodicWorkRequestBuilder<WeeklySummaryWorker>(7, TimeUnit.DAYS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "WeeklySummaryNotification",
            ExistingPeriodicWorkPolicy.KEEP,
            weeklyWorkRequest
        )

        val prefs = getSharedPreferences("spendix_prefs", android.content.Context.MODE_PRIVATE)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val pages by viewModel.pages.collectAsStateWithLifecycle()
            val darkTheme = state.isDarkMode ?: isSystemInDarkTheme()

            var showSplash by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
            var isAuthenticated by androidx.compose.runtime.remember { 
                androidx.compose.runtime.mutableStateOf(prefs.getBoolean("is_authenticated", false)) 
            }
            var showAccountScreen by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            var userName by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(prefs.getString("user_name", null)) }

            SmartSpendTheme(darkTheme = darkTheme) {
                // Which screen is showing. Deeper screens slide in from the right; going back slides them out.
                val route: Route = when {
                    isLocked && !showSplash -> Route.Lock
                    showSplash -> Route.Splash
                    !isAuthenticated -> Route.Login
                    state.selectedTransaction != null -> Route.Details(state.selectedTransaction!!)
                    pages.isNotEmpty() -> Route.Page(pages.last(), pages.size)
                    showAccountScreen -> Route.Account
                    else -> Route.Main
                }
                androidx.compose.animation.AnimatedContent(
                    targetState = route,
                    contentKey = { it.key },
                    transitionSpec = { routeTransition(initialState, targetState) },
                    label = "screens"
                ) { r ->
                com.smartspend.ai.ui.theme.AppearScope(r.key) {
                if (r is Route.Lock) {
                    com.smartspend.ai.security.LockScreen(onUnlockRequest = ::unlock, message = lockMessage)
                } else if (r is Route.Splash) {
                    com.smartspend.ai.ui.screens.SplashScreen(
                        onSplashFinished = { showSplash = false }
                    )
                } else if (r is Route.Login) {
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
                } else if (r is Route.Details) {
                    // Live copy while it's open; the remembered one while it slides away
                    val txn = state.selectedTransaction?.takeIf { it.id == r.txn.id } ?: r.txn
                    com.smartspend.ai.ui.screens.TransactionDetailsScreen(
                        transaction = txn,
                        viewModel = viewModel,
                        onBack = { viewModel.selectTransaction(null) }
                    )
                } else if (r is Route.Page) {
                    com.smartspend.ai.ui.screens.PageHost(r.entry, state, viewModel)
                } else if (r is Route.Account) {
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

/** The top-level screens, with how "deep" each one is so transitions know which way to slide. */
private sealed class Route(val key: String, val depth: Int) {
    data object Lock : Route("lock", 0)
    data object Splash : Route("splash", 0)
    data object Login : Route("login", 0)
    data object Main : Route("main", 1)
    data object Account : Route("account", 2)
    class Page(val entry: com.smartspend.ai.ui.model.PageEntry, size: Int) : Route("page$size:" + entry.page.toString(), 2 + size)
    class Details(val txn: com.smartspend.ai.data.Transaction) : Route("txn:" + txn.id, 20)
}

private fun routeTransition(from: Route, to: Route): androidx.compose.animation.ContentTransform {
    val spec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(380, easing = androidx.compose.animation.core.FastOutSlowInEasing)
    val fadeIn = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(260, delayMillis = 60))
    val fadeOut = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200))
    // Splash, lock and login just cross-fade with a soft zoom
    if (from.depth == 0 || to.depth == 0) {
        return androidx.compose.animation.ContentTransform(
            fadeIn + androidx.compose.animation.scaleIn(androidx.compose.animation.core.tween(420), initialScale = 0.96f),
            fadeOut
        )
    }
    val forward = to.depth >= from.depth
    val enter = androidx.compose.animation.slideInHorizontally(spec) { w -> if (forward) w / 3 else -w / 4 } + fadeIn
    val exit = androidx.compose.animation.slideOutHorizontally(spec) { w -> if (forward) -w / 5 else w / 3 } + fadeOut +
        androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(380), targetScale = if (forward) 0.96f else 1f)
    return androidx.compose.animation.ContentTransform(enter, exit, targetContentZIndex = if (forward) 1f else 0f)
}
