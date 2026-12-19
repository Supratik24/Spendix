package com.smartspend.ai.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionRepository
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.domain.RefundLinker
import com.smartspend.ai.domain.Subscriptions
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.i18n.tr
import com.smartspend.ai.ui.components.formatMoney
import com.smartspend.ai.ui.components.label
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** The notification text for a finished month. */
object MonthlyReport {
    data class Report(val title: String, val body: String)

    fun build(txns: List<Transaction>, cycle: YearMonth, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis()): Report? {
        fun cycleOf(t: Transaction) = BillingCycle.cycleOf(Instant.ofEpochMilli(t.occurredAt).atZone(zone).toLocalDate())
        val links = RefundLinker.link(txns)
        val refunded = RefundLinker.refundedByPurchase(txns, links)
        fun spent(c: YearMonth) = txns.filter { it.isSpend && cycleOf(it) == c }.sumOf { (it.ownSharePaise() - (refunded[it.id] ?: 0L)).coerceAtLeast(0) }
        val total = spent(cycle)
        if (total <= 0) return null
        val before = spent(cycle.minusMonths(1))
        val earned = txns.filter { it.isIncome && !it.isCreditCard && it.id !in links && cycleOf(it) == cycle }.sumOf { it.amountPaise }
        val top = txns.filter { it.isSpend && cycleOf(it) == cycle }.groupBy { it.category }
            .mapValues { e -> e.value.sumOf { it.ownSharePaise() } }.entries.sortedByDescending { it.value }.take(3)
        val name = BillingCycle.label(cycle, "MMMM")
        val change = when {
            before <= 0 -> ""
            else -> {
                val pct = ((total - before) * 100 / before).toInt()
                when {
                    pct <= -3 -> tr(" (%1\$s%% less than the month before)", -pct)
                    pct >= 3 -> tr(" (%1\$s%% more than the month before)", pct)
                    else -> tr(" (about the same as the month before)")
                }
            }
        }
        val lines = buildList {
            add(tr("You spent ₹%1\$s%2\$s.", formatMoney(total), change))
            if (top.isNotEmpty()) add(tr("Top: %1\$s.", top.joinToString(" · ") { "${it.key.label()} ₹${formatMoney(it.value)}" }))
            if (earned > 0) add(if (earned >= total) tr("You kept ₹%1\$s of what came in.", formatMoney(earned - total)) else tr("That's ₹%1\$s more than came in.", formatMoney(total - earned)))
            val rises = Subscriptions.list(txns, now).filter { it.priceRise }.map { it.payment.merchant }
            if (rises.isNotEmpty()) add(tr("Price went up: %1\$s.", rises.take(3).joinToString(", ")))
        }
        return Report(tr("Your %1\$s in a nutshell", name), lines.joinToString(" "))
    }
}

/** Once a day: if a month has finished since the last report, sends its summary. */
class MonthlyReportWorker(private val appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        com.smartspend.ai.i18n.L10n.init(appContext)
        BillingCycle.load(appContext)
        com.smartspend.ai.domain.ExpensePolicy.load(appContext)
        val prefs = appContext.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("enable_notifications", true)) return Result.success()
        val finished = BillingCycle.cycleOf(LocalDate.now()).minusMonths(1)
        val last = prefs.getString(PREF_LAST, null)?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        if (last == null) { prefs.edit().putString(PREF_LAST, finished.toString()).apply(); return Result.success() } // first run: start next month
        if (!finished.isAfter(last)) return Result.success()
        val report = MonthlyReport.build(TransactionRepository.from(appContext).getAll(), finished)
        if (report != null) Alerts.notify(appContext, "monthly_report", tr("Monthly report"), 7_101, report.title, report.body)
        prefs.edit().putString(PREF_LAST, finished.toString()).apply()
        return Result.success()
    }

    companion object {
        private const val PREF_LAST = "monthly_report_last"
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "MonthlyReport", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<MonthlyReportWorker>(1, TimeUnit.DAYS).setInitialDelay(2, TimeUnit.HOURS).build()
            )
        }
    }
}
