package com.smartspend.ai.work

import com.smartspend.ai.i18n.tr

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.smartspend.ai.R
import com.smartspend.ai.data.SmartSpendDatabase
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import java.util.Calendar

class WeeklySummaryWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        com.smartspend.ai.i18n.L10n.init(applicationContext)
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
            
            val totalSpent = weeklyTxns.filter { it.isSpend }.sumOf { it.amountPaise }
            val totalEarned = weeklyTxns.filter { it.isIncome }.sumOf { it.amountPaise }

            val spentStr = tr("Rs.") + (totalSpent.toDouble() / 100.0)
            val earnedStr = tr("Rs.") + (totalEarned.toDouble() / 100.0)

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

            val notification = NotificationCompat.Builder(appContext, channelId)
                .setSmallIcon(R.drawable.ic_notification_custom)
                .setContentTitle(tr("Your Weekly Summary \uD83D\uDCCA"))
                .setContentText(tr("You spent %1\$s and earned %2\$s this week.", spentStr, earnedStr))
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
