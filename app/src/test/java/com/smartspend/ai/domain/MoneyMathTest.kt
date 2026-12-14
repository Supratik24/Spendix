package com.smartspend.ai.domain

import com.smartspend.ai.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class MoneyMathTest {
    private val zone = ZoneId.systemDefault()
    private fun at(d: LocalDate) = d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
    private var seq = 0L
    private fun spend(rupees: Long, d: LocalDate) = Transaction(
        id = ++seq, amountPaise = rupees * 100, type = TransactionType.DEBIT, category = Category.FOOD, merchant = "x",
        occurredAt = at(d), source = TransactionSource.MANUAL, sender = null, fingerprint = "f$seq"
    )

    @Test fun scheduleDates() {
        assertEquals(LocalDate.of(2026, 12, 20), Schedules.firstDate(LocalDate.of(2026, 12, 14), 20))
        assertEquals(LocalDate.of(2027, 1, 5), Schedules.firstDate(LocalDate.of(2026, 12, 14), 5))
        assertEquals(LocalDate.of(2026, 12, 14), Schedules.firstDate(LocalDate.of(2026, 12, 14), 14))
        assertEquals(LocalDate.of(2027, 3, 5), Schedules.nextDate(LocalDate.of(2026, 12, 5), 5, 3))
    }

    @Test fun overallBudgetWithRollover() {
        BillingCycle.setForTest(1)
        val txns = listOf(
            spend(7_000, LocalDate.of(2026, 11, 10)),   // last month: 3,000 unused of 10,000
            spend(4_000, LocalDate.of(2026, 12, 3))
        )
        val cycle = YearMonth.of(2026, 12)
        val withRoll = OverallBudgetMath.compute(txns, cycle, 1_000_000, rollover = true)
        assertEquals(300_000L, withRoll.rolloverPaise)
        assertEquals(1_300_000L, withRoll.limitPaise)
        assertEquals(900_000L, withRoll.remainingPaise)
        val noRoll = OverallBudgetMath.compute(txns, cycle, 1_000_000, rollover = false)
        assertEquals(1_000_000L, noRoll.limitPaise)
        assertEquals(30_000L, OverallBudgetMath.perDayLeft(noRoll, 20))
        // Overspending last month doesn't reduce this month
        val over = OverallBudgetMath.compute(listOf(spend(12_000, LocalDate.of(2026, 11, 2))), cycle, 1_000_000, true)
        assertEquals(0L, over.rolloverPaise)
    }

    @Test fun emiFormulaMatchesBankCalculators() {
        // ₹10 lakh at 9% for 60 months ≈ ₹20,758
        assertEquals(20_758.0, LoanMath.emi(1_000_000_00, 900, 60) / 100.0, 1.0)
        // No-cost EMI: ₹60,000 over 6 months = ₹10,000
        assertEquals(10_000_00L, LoanMath.emi(60_000_00, 0, 6))
    }

    @Test fun loanStatusPartWayThrough() {
        val emi = LoanMath.emi(1_000_000_00, 900, 60)
        val loan = Loan(name = "Car", principalPaise = 1_000_000_00, annualRateBps = 900, tenureMonths = 60,
            firstEmiDate = LocalDate.of(2025, 1, 5).toEpochDay(), emiPaise = emi)
        val st = LoanMath.status(loan, LocalDate.of(2026, 12, 14))
        assertEquals(24, st.emisPaid)          // Jan 2025 … Dec 2026
        assertEquals(36, st.emisLeft)
        assertEquals(LocalDate.of(2027, 1, 5), st.nextEmiDate)
        assertEquals(LocalDate.of(2029, 12, 5), st.payoffDate)
        assertTrue(st.outstandingPaise in 650_000_00L..665_000_00L)

        val done = LoanMath.status(loan, LocalDate.of(2030, 6, 1))
        assertEquals(0, done.emisLeft)
        assertTrue(done.outstandingPaise < 100) // rounding only
    }

    @Test fun prepaymentShortensLoan() {
        val emi = LoanMath.emi(60_000_00, 0, 6)
        val loan = Loan(name = "Phone", principalPaise = 60_000_00, annualRateBps = 0, tenureMonths = 6,
            firstEmiDate = LocalDate.of(2026, 10, 1).toEpochDay(), emiPaise = emi, prepaidPaise = 20_000_00)
        val st = LoanMath.status(loan, LocalDate.of(2026, 12, 14)) // 3 paid → 30,000 left − 20,000 prepaid
        assertEquals(10_000_00L, st.outstandingPaise)
        assertEquals(1, st.emisLeft)
    }

    @Test fun iouSummaryAndNetWorth() {
        val today = LocalDate.of(2026, 12, 14)
        val ious = listOf(
            Iou(id = 1, person = "Rahul", direction = IouDirection.LENT, amountPaise = 2_000_00, repaidPaise = 500_00, dueDate = today.minusDays(1).toEpochDay()),
            Iou(id = 2, person = "Mom", direction = IouDirection.BORROWED, amountPaise = 5_000_00),
            Iou(id = 3, person = "Amit", direction = IouDirection.LENT, amountPaise = 1_000_00, repaidPaise = 1_000_00)
        )
        val s = IouMath.summarize(ious, today)
        assertEquals(1_500_00L, s.owedToYouPaise)
        assertEquals(5_000_00L, s.youOwePaise)
        assertEquals(listOf(1L), s.overdue.map { it.id })

        val bank = Transaction(id = 50, amountPaise = 100_00, type = TransactionType.DEBIT, category = Category.FOOD, merchant = "x",
            occurredAt = at(today), source = TransactionSource.SMS, sender = "AD-HDFCBK", fingerprint = "b",
            rawBody = "Rs 100 debited from A/c XX1234. Avl Bal Rs 50,000.00")
        val nw = NetWorthMath.compute(
            txns = listOf(bank),
            assets = listOf(Asset(name = "Zerodha", kind = AssetKind.INVESTMENT, valuePaise = 1_00_000_00)),
            loans = emptyList(), ious = ious, cardBills = emptyList(), cashAdjustPaise = 0, today = today
        )
        val expectedBank = AccountsAnalyzer.balance(bank.rawBody!!) ?: 0L
        assertEquals(expectedBank + 1_00_000_00 + 1_500_00 - 5_000_00, nw.netPaise)
    }
}
