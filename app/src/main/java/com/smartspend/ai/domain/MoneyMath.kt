package com.smartspend.ai.domain

import com.smartspend.ai.i18n.tr

import com.smartspend.ai.data.Asset
import com.smartspend.ai.data.CardBill
import com.smartspend.ai.data.Iou
import com.smartspend.ai.data.IouDirection
import com.smartspend.ai.data.Loan
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.isSpend
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToLong

/** Dates for scheduled entries. */
object Schedules {
    /** First date on or after [from] that falls on [dayOfMonth]. */
    fun firstDate(from: LocalDate, dayOfMonth: Int): LocalDate {
        val day = dayOfMonth.coerceIn(1, 28)
        val thisMonth = from.withDayOfMonth(day)
        return if (thisMonth.isBefore(from)) thisMonth.plusMonths(1) else thisMonth
    }

    fun nextDate(after: LocalDate, dayOfMonth: Int, intervalMonths: Int): LocalDate =
        after.plusMonths(intervalMonths.coerceAtLeast(1).toLong()).withDayOfMonth(dayOfMonth.coerceIn(1, 28))

    fun intervalLabel(months: Int): String = when (months) {
        1 -> tr("Monthly"); 3 -> tr("Quarterly"); 6 -> tr("Every 6 months"); 12 -> tr("Yearly"); else -> tr("Every %1\$s months", months)
    }
}

/** A limit for all spending in the month, with optional rollover of last month's unused amount. */
data class OverallBudget(
    val basePaise: Long,
    val rolloverPaise: Long,
    val spentPaise: Long
) {
    val limitPaise: Long get() = basePaise + rolloverPaise
    val remainingPaise: Long get() = limitPaise - spentPaise
    val fraction: Float get() = if (limitPaise <= 0) 0f else spentPaise.toFloat() / limitPaise
}

object OverallBudgetMath {
    fun spent(txns: List<Transaction>, cycle: YearMonth): Long =
        txns.filter { it.isSpend && it.yearMonth() == cycle }.sumOf { it.ownSharePaise() }

    /** Rollover carries only last month's unused amount (it doesn't pile up month after month). */
    fun compute(txns: List<Transaction>, cycle: YearMonth, basePaise: Long, rollover: Boolean): OverallBudget {
        val carried = if (rollover) (basePaise - spent(txns, cycle.minusMonths(1))).coerceAtLeast(0) else 0
        // Don't carry anything into the first month the app has data for
        val hasHistory = txns.any { it.yearMonth() < cycle }
        return OverallBudget(basePaise, if (hasHistory) carried else 0, spent(txns, cycle))
    }

    /** Amount you can spend per day for the rest of the cycle. */
    fun perDayLeft(b: OverallBudget, daysLeft: Int): Long =
        if (b.remainingPaise <= 0) 0 else b.remainingPaise / daysLeft.coerceAtLeast(1)
}

data class LoanStatus(
    val loan: Loan,
    val emisPaid: Int,
    val emisLeft: Int,
    val outstandingPaise: Long,
    val nextEmiDate: LocalDate?,
    val payoffDate: LocalDate?,
    val interestLeftPaise: Long
) {
    val paidFraction: Float get() =
        if (loan.principalPaise <= 0) 1f else (1f - outstandingPaise.toFloat() / loan.principalPaise).coerceIn(0f, 1f)
}

object LoanMath {
    /** Standard EMI formula: P·r·(1+r)^n / ((1+r)^n − 1). */
    fun emi(principalPaise: Long, annualRateBps: Int, months: Int): Long {
        if (months <= 0) return principalPaise
        val r = annualRateBps / 10_000.0 / 12
        if (r == 0.0) return ceil(principalPaise.toDouble() / months).toLong()
        val f = (1 + r).pow(months)
        return (principalPaise * r * f / (f - 1)).roundToLong()
    }

    fun status(loan: Loan, today: LocalDate = LocalDate.now()): LoanStatus {
        val first = LocalDate.ofEpochDay(loan.firstEmiDate)
        val paid = if (today.isBefore(first)) 0
            else (ChronoUnit.MONTHS.between(first, today).toInt() + 1).coerceAtMost(loan.tenureMonths)
        val r = loan.annualRateBps / 10_000.0 / 12
        val p = loan.principalPaise.toDouble()
        val afterPaid = if (r == 0.0) p - loan.emiPaise * paid
            else p * (1 + r).pow(paid) - loan.emiPaise * ((1 + r).pow(paid) - 1) / r
        val outstanding = (afterPaid - loan.prepaidPaise).roundToLong().coerceAtLeast(0)

        val left = when {
            outstanding == 0L -> 0
            r == 0.0 -> ceil(outstanding.toDouble() / loan.emiPaise.coerceAtLeast(1)).toInt()
            loan.emiPaise <= outstanding * r -> loan.tenureMonths - paid // EMI doesn't cover interest: use the schedule
            else -> ceil(-ln(1 - r * outstanding / loan.emiPaise) / ln(1 + r)).toInt()
        }.coerceAtLeast(0)

        val next = if (left == 0) null else first.plusMonths(paid.toLong())
        val payoff = if (left == 0) null else first.plusMonths((paid + left - 1).toLong())
        val interestLeft = (loan.emiPaise * left - outstanding).coerceAtLeast(0)
        return LoanStatus(loan, paid, left, outstanding, next, payoff, interestLeft)
    }
}

data class IouSummary(val owedToYouPaise: Long, val youOwePaise: Long, val overdue: List<Iou>)

object IouMath {
    fun summarize(ious: List<Iou>, today: LocalDate = LocalDate.now()): IouSummary {
        val open = ious.filter { !it.isSettled }
        return IouSummary(
            owedToYouPaise = open.filter { it.direction == IouDirection.LENT }.sumOf { it.outstandingPaise },
            youOwePaise = open.filter { it.direction == IouDirection.BORROWED }.sumOf { it.outstandingPaise },
            overdue = open.filter { it.dueDate != null && it.dueDate < today.toEpochDay() }
        )
    }
}

data class NetWorthLine(val label: String, val valuePaise: Long, val isLiability: Boolean, val note: String? = null)

data class NetWorth(val lines: List<NetWorthLine>) {
    val assetsPaise: Long get() = lines.filter { !it.isLiability }.sumOf { it.valuePaise }
    val liabilitiesPaise: Long get() = lines.filter { it.isLiability }.sumOf { it.valuePaise }
    val netPaise: Long get() = assetsPaise - liabilitiesPaise
}

object NetWorthMath {
    /**
     * Bank balances (latest reported by SMS) + cash + things you added − loans − open card bills
     * − money you owe, + money owed to you.
     */
    fun compute(
        txns: List<Transaction>,
        assets: List<Asset>,
        loans: List<Loan>,
        ious: List<Iou>,
        cardBills: List<CardBill>,
        cashAdjustPaise: Long,
        today: LocalDate = LocalDate.now()
    ): NetWorth {
        val lines = mutableListOf<NetWorthLine>()
        AccountsAnalyzer.summarize(txns).filter { !it.isCard && it.balancePaise != null }.forEach { a ->
            lines += NetWorthLine(a.label, a.balancePaise!!, false, "from SMS")
        }
        val cash = CashWallet.summarize(txns).balancePaise + cashAdjustPaise
        if (cash != 0L) lines += NetWorthLine("Cash in hand", cash.coerceAtLeast(0), false)
        assets.forEach { lines += NetWorthLine(it.name, it.valuePaise, it.kind.isLiability, it.kind.label) }
        val iou = IouMath.summarize(ious, today)
        if (iou.owedToYouPaise > 0) lines += NetWorthLine("Owed to you", iou.owedToYouPaise, false, "IOUs")
        if (iou.youOwePaise > 0) lines += NetWorthLine("You owe", iou.youOwePaise, true, "IOUs")
        loans.map { LoanMath.status(it, today) }.filter { it.outstandingPaise > 0 }.forEach {
            lines += NetWorthLine(it.loan.name, it.outstandingPaise, true, "loan")
        }
        val todayMillis = today.toEpochDay() * 86_400_000L
        cardBills.filter { !it.isPaid && it.dueDate >= todayMillis - 30 * 86_400_000L }
            .groupBy { it.cardLabel }
            .forEach { (card, bills) -> lines += NetWorthLine(card, bills.maxBy { it.receivedAt }.amountDuePaise, true, "card bill") }
        return NetWorth(lines)
    }
}
