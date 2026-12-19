package com.smartspend.ai.work

import com.smartspend.ai.i18n.tr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartspend.ai.MainActivity
import com.smartspend.ai.R
import com.smartspend.ai.data.SmartSpendDatabase
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.ui.components.formatMoney

class WeeklySummaryWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        com.smartspend.ai.i18n.L10n.init(applicationContext)
        com.smartspend.ai.domain.ExpensePolicy.load(appContext)
        val prefs = appContext.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enable_notifications", true)) {
            return Result.success()
        }

        try {
            val db = SmartSpendDatabase.get(appContext)
            val transactions = db.transactions().getAll()

            val now = System.currentTimeMillis()
            val oneWeekAgo = now - 7 * 24 * 60 * 60 * 1000L

            val weeklyTxns = transactions.filter { it.occurredAt in oneWeekAgo..now }
            
            val totalSpent = weeklyTxns.filter { it.isSpend }.sumOf { it.ownSharePaise() }
            val totalEarned = weeklyTxns.filter { it.isIncome }.sumOf { it.ownSharePaise() }

            val spentStr = "₹" + formatMoney(totalSpent)
            val earnedStr = "₹" + formatMoney(totalEarned)

            val notificationManager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channelId = "weekly_summary"
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = NotificationChannel(
                    channelId,
                    tr("Weekly Summary"),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = tr("Weekly spending and earning summaries")
                }
                notificationManager.createNotificationChannel(channel)
            }

            val launchIntent = Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val contentIntent = PendingIntent.getActivity(
                appContext,
                1001,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_notification_custom)
                .setContentTitle(tr("Your Weekly Summary \uD83D\uDCCA"))
                .setContentText(tr("You spent %1\$s and earned %2\$s this week.", spentStr, earnedStr))
                .setContentIntent(contentIntent)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()

            notificationManager.notify(1001, notification)

            return Result.success()
        } catch (e: Exception) {
            e.printStackTrace()
            return Result.failure()
        }
    }
}
