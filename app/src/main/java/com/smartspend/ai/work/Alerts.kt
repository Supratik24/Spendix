package com.smartspend.ai.work

import com.smartspend.ai.i18n.tr

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smartspend.ai.MainActivity
import com.smartspend.ai.R
import com.smartspend.ai.data.TransactionRepository
import com.smartspend.ai.domain.BudgetMath
import com.smartspend.ai.domain.RecurringDetector
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.label
import com.smartspend.ai.widget.SpendWidgetProvider
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/** Budget alerts and bill reminders. Each alert fires once (remembered in prefs). */
object Alerts {
    private const val PREFS = "spendix_prefs"
    private const val BUDGET_CHANNEL = "budget_alerts"
    private const val BILL_CHANNEL = "bill_reminders"
    private const val DAY = 86_400_000L

    /** Call after transactions are added or changed. */
    suspend fun onTransactionsChanged(context: Context) {
        runCatching { checkBudgets(context) }
        SpendWidgetProvider.refresh(context)
    }

    suspend fun checkBudgets(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enable_budget_alerts", true)) return
        val repo = TransactionRepository.from(context)
        com.smartspend.ai.domain.BillingCycle.load(context)
        com.smartspend.ai.domain.ExpensePolicy.load(context)
        val month = com.smartspend.ai.domain.BillingCycle.current()
        val all = repo.getAll()
        val statuses = BudgetMath.statuses(repo.planning.getBudgets(), all, month)
        BudgetPrefs.base(context)?.let { base ->
            val b = com.smartspend.ai.domain.OverallBudgetMath.compute(all, month, base, BudgetPrefs.rollover(context))
            val pct = (b.fraction * 100).toInt()
            val top = listOf(100, 80).firstOrNull { pct >= it }
            if (top != null) {
                val key = "budget_alert_OVERALL_${month}_${top}"
                if (!prefs.getBoolean(key, false)) {
                    prefs.edit().putBoolean(key, true).apply()
                    notify(
                        context, BUDGET_CHANNEL, tr("Budget alerts"), key.hashCode(),
                        if (top >= 100) tr("Monthly budget exceeded") else tr("Monthly budget at %1\$s%%", top),
                        tr("Spent ₹%1\$s of ₹%2\$s this month", formatMoney(b.spentPaise), formatMoney(b.limitPaise))
                    )
                }
            }
        }
        statuses.forEach { s ->
            val top = BudgetMath.crossedThresholds(s).maxOrNull() ?: return@forEach
            val key = "budget_alert_${s.category}_${month}_${top}"
            if (prefs.getBoolean(key, false)) return@forEach
            prefs.edit().putBoolean(key, true).apply()
            val title = if (top >= 100) tr("%1\$s budget exceeded", s.category.label()) else tr("%1\$s budget at %2\$s%%", s.category.label(), top)
            val text = tr("Spent ₹%1\$s of ₹%2\$s this month", formatMoney(s.spentPaise), formatMoney(s.limitPaise)) +
                if (s.remainingPaise > 0) tr(" · ₹%1\$s left", formatMoney(s.remainingPaise)) else ""
            notify(context, BUDGET_CHANNEL, tr("Budget alerts"), key.hashCode(), title, text)
        }
    }

    suspend fun checkBills(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enable_bill_reminders", true)) return
        val repo = TransactionRepository.from(context)
        val now = System.currentTimeMillis()

        repo.planning.getCardBills().filter { !it.isPaid && it.dueDate in now..(now + 3 * DAY) }.forEach { bill ->
            val key = "bill_reminder_${bill.fingerprint}"
            if (prefs.getBoolean(key, false)) return@forEach
            prefs.edit().putBoolean(key, true).apply()
            val days = ((bill.dueDate - now) / DAY).toInt()
            val title = when {
                days <= 0 -> tr("%1\$s bill due today", bill.cardLabel)
                days == 1 -> tr("%1\$s bill due in 1 day", bill.cardLabel)
                else -> tr("%1\$s bill due in %2\$s days", bill.cardLabel, days)
            }
            notify(
                context, BILL_CHANNEL, tr("Bill reminders"), key.hashCode(),
                title,
                tr("Amount due ₹%1\$s", formatMoney(bill.amountDuePaise)) + (bill.minDuePaise?.let { tr(" · minimum ₹%1\$s", formatMoney(it)) } ?: "")
            )
        }

        RecurringDetector.detect(repo.getAll(), now)
            .filter { it.nextExpectedAt in now..(now + 2 * DAY) }
            .forEach { r ->
                val key = "recurring_reminder_${r.merchant.lowercase()}_${r.nextExpectedAt / DAY}"
                if (prefs.getBoolean(key, false)) return@forEach
                prefs.edit().putBoolean(key, true).apply()
                notify(
                    context, BILL_CHANNEL, tr("Bill reminders"), key.hashCode(),
                    tr("%1\$s payment coming up", r.merchant),
                    tr("%1\$s payment of about ₹%2\$s is due soon", r.frequencyLabel, formatMoney(r.typicalAmountPaise))
                )
            }
    }

    fun notify(context: Context, channelId: String, channelName: String, id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(channelId, channelName, NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(
            id,
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification_custom)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }
}

/** Overall monthly budget, kept in prefs (null = not set). */
object BudgetPrefs {
    const val BASE = "overall_budget_paise"
    const val ROLLOVER = "overall_budget_rollover"
    private fun p(c: Context) = c.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
    fun base(c: Context): Long? = p(c).getLong(BASE, 0L).takeIf { it > 0 }
    fun rollover(c: Context): Boolean = p(c).getBoolean(ROLLOVER, false)
    fun set(c: Context, basePaise: Long?, rollover: Boolean) {
        p(c).edit().apply { if (basePaise == null || basePaise <= 0) remove(BASE) else putLong(BASE, basePaise) }
            .putBoolean(ROLLOVER, rollover).apply()
    }
}

/** Adds due scheduled entries and tells the user about them. */
object ScheduledRunner {
    suspend fun run(context: Context) {
        val added = TransactionRepository.from(context).runScheduled()
        if (added.isEmpty()) return
        val text = added.joinToString(", ") { (s, paise) -> "${s.label} ₹${formatMoney(paise)}" }
        Alerts.notify(
            context, "scheduled_entries", tr("Scheduled entries"), "scheduled_${System.currentTimeMillis() / 86_400_000L}".hashCode(),
            if (added.size == 1) tr("Added %1\$s", added[0].first.label) else tr("Added %1\$s scheduled entries", added.size), text
        )
        Alerts.onTransactionsChanged(context)
    }
}

/** Runs once a day: scheduled entries, budget alerts, bill reminders, widget refresh. */
class DailyReminderWorker(private val appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        com.smartspend.ai.i18n.L10n.init(appContext)
        com.smartspend.ai.domain.BillingCycle.load(appContext)
        com.smartspend.ai.domain.ExpensePolicy.load(appContext)
        ScheduledRunner.run(appContext)
        Alerts.checkBudgets(appContext)
        Alerts.checkBills(appContext)
        SpendWidgetProvider.refresh(appContext)
        Result.success()
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "DailyReminders",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<DailyReminderWorker>(1, TimeUnit.DAYS).build()
            )
        }
    }
}

/**
 * Evening nudge to log cash spending, which SMS can't see. Skipped on days you already
 * added something by hand.
 */
class CashReminderWorker(private val appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        com.smartspend.ai.i18n.L10n.init(appContext)
        val prefs = appContext.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PREF_ENABLED, false)) return Result.success()
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val loggedToday = TransactionRepository.from(appContext).getAll().any {
            it.source == com.smartspend.ai.data.TransactionSource.MANUAL &&
                java.time.Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() == today &&
                !it.notes.orEmpty().startsWith("Added automatically")
        }
        if (loggedToday) return Result.success()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel("daily_reminder", tr("Daily reminder"), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val add = PendingIntent.getActivity(
            appContext, 21,
            Intent(appContext, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_ADD, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(
            7_001,
            NotificationCompat.Builder(appContext, "daily_reminder")
                .setSmallIcon(R.drawable.ic_notification_custom)
                .setContentTitle(tr("Spent any cash today?"))
                .setContentText(tr("SMS can't see cash. Tap to log it in a few seconds."))
                .setContentIntent(add)
                .setAutoCancel(true)
                .build()
        )
        return Result.success()
    }

    companion object {
        const val PREF_ENABLED = "enable_cash_reminder"
        const val PREF_HOUR = "cash_reminder_hour"
        private const val WORK = "CashReminder"

        /** (Re)schedules for the chosen hour, or cancels when turned off. */
        fun schedule(context: Context) {
            val prefs = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
            val wm = WorkManager.getInstance(context)
            if (!prefs.getBoolean(PREF_ENABLED, false)) { wm.cancelUniqueWork(WORK); return }
            val hour = prefs.getInt(PREF_HOUR, 21).coerceIn(0, 23)
            val now = java.time.ZonedDateTime.now()
            var next = now.withHour(hour).withMinute(0).withSecond(0).withNano(0)
            if (!next.isAfter(now)) next = next.plusDays(1)
            val delay = java.time.Duration.between(now, next).toMinutes()
            wm.enqueueUniquePeriodicWork(
                WORK,
                ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                PeriodicWorkRequestBuilder<CashReminderWorker>(1, TimeUnit.DAYS)
                    .setInitialDelay(delay, TimeUnit.MINUTES)
                    .build()
            )
        }
    }
}
