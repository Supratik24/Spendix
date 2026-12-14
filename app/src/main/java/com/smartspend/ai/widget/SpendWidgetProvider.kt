package com.smartspend.ai.widget

import com.smartspend.ai.i18n.tr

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
import com.smartspend.ai.data.isSpend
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

    override fun onReceive(context: Context, intent: Intent) {
        com.smartspend.ai.i18n.L10n.init(context)
        if (intent.action == ACTION_QUICK_ADD) {
            val id = intent.getLongExtra(EXTRA_TEMPLATE_ID, -1)
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val repo = com.smartspend.ai.data.TransactionRepository.from(context)
                    val t = repo.money.getTemplate(id)
                    if (t != null) {
                        repo.addTemplateEntry(t)
                        com.smartspend.ai.work.Alerts.onTransactionsChanged(context)
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            android.widget.Toast.makeText(context, tr("Added %1\$s ₹%2\$s", t.label, formatMoney(t.amountPaise)), android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                } finally { pending.finish() }
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { render(context, manager, ids) } finally { pending.finish() }
        }
    }

    companion object {
        const val ACTION_QUICK_ADD = "com.smartspend.ai.widget.QUICK_ADD"
        const val EXTRA_TEMPLATE_ID = "template_id"
        private val chipIds = intArrayOf(R.id.widget_t1, R.id.widget_t2, R.id.widget_t3)

        /** Re-renders every placed widget. Safe to call when none are placed. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, SpendWidgetProvider::class.java))
            if (ids.isNotEmpty()) render(context, manager, ids)
        }

        private suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            com.smartspend.ai.domain.BillingCycle.load(context)
            val month = com.smartspend.ai.domain.BillingCycle.current()
            val db = SmartSpendDatabase.get(context)
            val debits = db.transactions().getAll().filter { it.isSpend }
            val templates = db.money().getTemplates().take(3)
            var todayPaise = 0L
            var monthPaise = 0L
            debits.forEach { t ->
                val d = Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate()
                if (com.smartspend.ai.domain.BillingCycle.cycleOf(d) == month) {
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
                setTextViewText(R.id.widget_month, tr("This month ₹%1\$s", formatMoney(monthPaise)))
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_add, add)
                setViewVisibility(R.id.widget_templates, if (templates.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE)
                chipIds.forEachIndexed { i, viewId ->
                    val t = templates.getOrNull(i)
                    if (t == null) {
                        setViewVisibility(viewId, android.view.View.INVISIBLE)
                    } else {
                        setViewVisibility(viewId, android.view.View.VISIBLE)
                        setTextViewText(viewId, "${t.label} ₹${formatMoney(t.amountPaise)}")
                        val pi = PendingIntent.getBroadcast(
                            context, 100 + t.id.toInt(),
                            Intent(context, SpendWidgetProvider::class.java)
                                .setAction(ACTION_QUICK_ADD)
                                .putExtra(EXTRA_TEMPLATE_ID, t.id),
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                        )
                        setOnClickPendingIntent(viewId, pi)
                    }
                }
            }
            ids.forEach { manager.updateAppWidget(it, views) }
        }
    }
}
