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
import com.smartspend.ai.ui.components.label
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

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, newOptions: android.os.Bundle) {
        // Resized on an older phone: re-pick the small/medium/large layout
        onUpdate(context, manager, intArrayOf(id))
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        ids.forEach { WidgetPrefs.delete(context, it) }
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

        private enum class Size { SMALL, MEDIUM, LARGE }

        private fun layoutFor(size: Size) = when (size) {
            Size.SMALL -> R.layout.widget_small
            Size.MEDIUM -> R.layout.widget_spend
            Size.LARGE -> R.layout.widget_large
        }

        /** Size bucket from the widget's current size on the home screen (in dp). */
        private fun sizeFor(widthDp: Float, heightDp: Float): Size = when {
            heightDp < 100f || widthDp < 150f -> Size.SMALL
            heightDp >= 180f && widthDp >= 220f -> Size.LARGE
            else -> Size.MEDIUM
        }

        private class Data(
            val todayPaise: Long, val monthPaise: Long,
            val safe: com.smartspend.ai.domain.SafeToSpend?,
            val budgetPaise: Long?,
            val topCats: List<Pair<com.smartspend.ai.data.Category, Long>>,
            val templates: List<com.smartspend.ai.data.QuickTemplate>,
        )

        internal suspend fun render(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            com.smartspend.ai.domain.BillingCycle.load(context)
            com.smartspend.ai.domain.ExpensePolicy.load(context)
            val month = com.smartspend.ai.domain.BillingCycle.current()
            val db = SmartSpendDatabase.get(context)
            val all = db.transactions().getAll()
            val budget = com.smartspend.ai.work.BudgetPrefs.base(context)
            val safe = runCatching { com.smartspend.ai.domain.SafeToSpendCalc.compute(all, budget, today, zone) }.getOrNull()
            var todayPaise = 0L
            var monthPaise = 0L
            val byCat = HashMap<com.smartspend.ai.data.Category, Long>()
            all.filter { it.isSpend }.forEach { t ->
                val d = Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate()
                if (com.smartspend.ai.domain.BillingCycle.cycleOf(d) == month) {
                    val v = t.ownSharePaise()
                    monthPaise += v
                    byCat[t.category] = (byCat[t.category] ?: 0L) + v
                    if (d == today) todayPaise += v
                }
            }
            val data = Data(todayPaise, monthPaise, safe, budget,
                byCat.entries.sortedByDescending { it.value }.take(3).map { it.key to it.value },
                db.money().getTemplates().take(3))

            ids.forEach { id ->
                val settings = WidgetPrefs.load(context, id)
                val views = if (android.os.Build.VERSION.SDK_INT >= 31) {
                    // The launcher picks the right one as the user resizes, with no app round-trip
                    RemoteViews(mapOf(
                        android.util.SizeF(110f, 40f) to build(context, Size.SMALL, settings, data),
                        android.util.SizeF(150f, 100f) to build(context, Size.MEDIUM, settings, data),
                        android.util.SizeF(220f, 180f) to build(context, Size.LARGE, settings, data),
                    ))
                } else {
                    val o = manager.getAppWidgetOptions(id)
                    val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180).toFloat()
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110).toFloat()
                    build(context, sizeFor(w, h), settings, data)
                }
                manager.updateAppWidget(id, views)
            }
        }

        private fun build(context: Context, size: Size, s: WidgetSettings, d: Data): RemoteViews {
            val light = s.style == WidgetStyle.LIGHT
            val ink = if (light) 0xFF18181B.toInt() else 0xFFFFFFFF.toInt()
            val muted = if (light) 0xFF4B4B55.toInt() else 0xFFD4D4DB.toInt()
            val accent = if (light) 0xFF4338CA.toInt() else 0xFFB4BFFF.toInt()
            val gone = android.view.View.GONE
            val visible = android.view.View.VISIBLE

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

            val (label, amount) = when (s.main) {
                WidgetMain.TODAY -> tr("Spent today") to d.todayPaise
                WidgetMain.MONTH -> tr("Spent this month") to d.monthPaise
                WidgetMain.LEFT -> if (d.safe != null) tr("Left to spend today") to d.safe.leftTodayPaise
                                   else tr("Spent today") to d.todayPaise
            }

            return RemoteViews(context.packageName, layoutFor(size)).apply {
                setInt(R.id.widget_root, "setBackgroundResource", when (s.style) {
                    WidgetStyle.DARK -> R.drawable.widget_background
                    WidgetStyle.LIGHT -> R.drawable.widget_background_light
                    WidgetStyle.CLEAR -> R.drawable.widget_background_clear
                })
                setInt(R.id.widget_add, "setBackgroundResource", if (light) R.drawable.widget_add_background_dark else R.drawable.widget_add_background)
                setTextColor(R.id.widget_add, if (light) 0xFFFFFFFF.toInt() else 0xFF18181B.toInt())
                setTextViewText(R.id.widget_label, label.uppercase())
                setTextColor(R.id.widget_label, muted)
                setTextViewText(R.id.widget_today, (if (amount < 0) "−₹" else "₹") + formatMoney(kotlin.math.abs(amount)))
                setTextColor(R.id.widget_today, if (amount < 0) 0xFFFF8A8A.toInt() else ink)
                setContentDescription(R.id.widget_add, tr("Add transaction"))
                setOnClickPendingIntent(R.id.widget_root, open)
                setOnClickPendingIntent(R.id.widget_add, add)
                if (size == Size.SMALL) return@apply

                // Second line: whatever the big number isn't showing
                setTextViewText(R.id.widget_month, when (s.main) {
                    WidgetMain.MONTH -> tr("Today ₹%1\$s", formatMoney(d.todayPaise))
                    else -> tr("This month ₹%1\$s", formatMoney(d.monthPaise))
                })
                setTextColor(R.id.widget_month, muted)
                val safe = d.safe
                if (safe != null && s.main != WidgetMain.LEFT) {
                    setViewVisibility(R.id.widget_safe, visible)
                    setTextViewText(R.id.widget_safe,
                        if (safe.leftTodayPaise >= 0) tr("₹%1\$s left today", formatMoney(safe.leftTodayPaise))
                        else tr("₹%1\$s over today", formatMoney(-safe.leftTodayPaise)))
                    setTextColor(R.id.widget_safe, accent)
                } else if (safe != null) {
                    setViewVisibility(R.id.widget_safe, visible)
                    setTextViewText(R.id.widget_safe, tr("Spent today ₹%1\$s", formatMoney(d.todayPaise)))
                    setTextColor(R.id.widget_safe, accent)
                } else setViewVisibility(R.id.widget_safe, gone)

                val showChips = s.showQuickAdd && d.templates.isNotEmpty()
                setViewVisibility(R.id.widget_templates, if (showChips) visible else gone)
                chipIds.forEachIndexed { i, viewId ->
                    val t = d.templates.getOrNull(i)
                    if (!showChips || t == null) {
                        setViewVisibility(viewId, android.view.View.INVISIBLE)
                    } else {
                        setViewVisibility(viewId, visible)
                        setTextViewText(viewId, "${t.label} ₹${formatMoney(t.amountPaise)}")
                        setTextColor(viewId, ink)
                        setInt(viewId, "setBackgroundResource", if (light) R.drawable.widget_chip_background_light else R.drawable.widget_chip_background)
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
                if (size != Size.LARGE) return@apply

                // Large only: progress against the monthly budget, and the top categories
                val budget = d.budgetPaise
                if (budget != null && budget > 0) {
                    setViewVisibility(R.id.widget_progress, visible)
                    setProgressBar(R.id.widget_progress, 100, ((d.monthPaise * 100) / budget).toInt().coerceIn(0, 100), false)
                    setTextViewText(R.id.widget_month, tr("This month ₹%1\$s of ₹%2\$s", formatMoney(d.monthPaise), formatMoney(budget)))
                } else setViewVisibility(R.id.widget_progress, gone)
                if (s.showCategories && d.topCats.isNotEmpty()) {
                    setViewVisibility(R.id.widget_cats, visible)
                    setTextViewText(R.id.widget_cats, d.topCats.joinToString("\n") { (c, v) -> "${c.label()}  ₹${formatMoney(v)}" })
                    setTextColor(R.id.widget_cats, ink)
                } else setViewVisibility(R.id.widget_cats, gone)
            }
        }
    }
}
