package com.smartspend.ai.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.smartspend.ai.MainActivity
import com.smartspend.ai.R
import com.smartspend.ai.data.SmartSpendDatabase
import com.smartspend.ai.data.TransactionType
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.ui.components.formatMoney
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Home-screen widget: today's spend, this month's spend and a "+" quick-add button. */
class SpendWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { render(context, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        /** Re-renders every placed widget. Safe to call when none are placed. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, SpendWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val month = YearMonth.now(zone)
            val debits = SmartSpendDatabase.get(context).transactions().getAll().filter { it.type == TransactionType.DEBIT }
            var todayPaise = 0L
            var monthPaise = 0L
            debits.forEach { t ->
                val d = Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate()
                if (YearMonth.from(d) == month) {
                    monthPaise += t.ownSharePaise()
                    if (d == today) todayPaise += t.ownSharePaise()
                }
            }

            val open = PendingIntent.getActivity(
                context, 10, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val add = PendingIntent.getActivity(
                context, 11,
                Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_ADD, true)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val views = RemoteViews(context.packageName, R.layout.widget_spend).apply {
                setTextViewText(R.id.widget_today, "₹${formatMoney(todayPaise)}")
                setTextViewText(R.id.widget_month, "This month ₹${formatMoney(monthPaise)}")
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_add, add)
            }
            ids.forEach { manager.updateAppWidget(it, views) }
        }
    }
}
