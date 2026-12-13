package com.smartspend.ai.work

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
        val month = YearMonth.now()
        val statuses = BudgetMath.statuses(repo.planning.getBudgets(), repo.getAll(), month)
        statuses.forEach { s ->
            val top = BudgetMath.crossedThresholds(s).maxOrNull() ?: return@forEach
            val key = "budget_alert_${s.category}_${month}_$top"
            if (prefs.getBoolean(key, false)) return@forEach
            prefs.edit().putBoolean(key, true).apply()
            val title = if (top >= 100) "${s.category.label()} budget exceeded" else "${s.category.label()} budget at $top%"
            val text = "Spent ₹${formatMoney(s.spentPaise)} of ₹${formatMoney(s.limitPaise)} this month" +
                if (s.remainingPaise > 0) " · ₹${formatMoney(s.remainingPaise)} left" else ""
            notify(context, BUDGET_CHANNEL, "Budget alerts", key.hashCode(), title, text)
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
            notify(
                context, BILL_CHANNEL, "Bill reminders", key.hashCode(),
                "${bill.cardLabel} bill due ${if (days <= 0) "today" else "in $days day${if (days > 1) "s" else ""}"}",
                "Amount due ₹${formatMoney(bill.amountDuePaise)}" + (bill.minDuePaise?.let { " · minimum ₹${formatMoney(it)}" } ?: "")
            )
        }

        RecurringDetector.detect(repo.getAll(), now)
            .filter { it.nextExpectedAt in now..(now + 2 * DAY) }
            .forEach { r ->
                val key = "recurring_reminder_${r.merchant.lowercase()}_${r.nextExpectedAt / DAY}"
                if (prefs.getBoolean(key, false)) return@forEach
                prefs.edit().putBoolean(key, true).apply()
                notify(
                    context, BILL_CHANNEL, "Bill reminders", key.hashCode(),
                    "${r.merchant} payment coming up",
                    "${r.frequencyLabel} payment of about ₹${formatMoney(r.typicalAmountPaise)} is due soon"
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

/** Runs once a day: budget alerts, bill reminders, widget refresh. */
class DailyReminderWorker(private val appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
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
