package com.smartspend.ai.domain

import com.smartspend.ai.data.*
import com.smartspend.ai.sms.CardBillParser
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class FinanceInsightsTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(date: LocalDate) = date.atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
    private var seq = 0
    private fun debit(merchant: String?, rupees: Long, date: LocalDate, category: Category = Category.OTHER, split: String? = null) = Transaction(
        amountPaise = rupees * 100, type = TransactionType.DEBIT, category = category, merchant = merchant,
        occurredAt = at(date), sender = "AD-HDFCBK", fingerprint = "f${seq++}", splitInfo = split
    )

    @Test fun monthlySubscriptionIsDetected() {
        val txns = (0..3).map { debit("Netflix", 649, LocalDate.of(2026, 8, 5).plusMonths(it.toLong())) }
        val now = at(LocalDate.of(2026, 11, 20))
        val r = RecurringDetector.detect(txns, now).single()
        assertEquals("Netflix", r.merchant)
        assertEquals("Monthly", r.frequencyLabel)
        assertEquals(64900L, r.typicalAmountPaise)
        assertTrue(r.nextExpectedAt > now)
    }

    @Test fun randomShoppingIsNotRecurring() {
        val txns = listOf(
            debit("Amazon", 300, LocalDate.of(2026, 9, 1)),
            debit("Amazon", 4000, LocalDate.of(2026, 9, 9)),
            debit("Amazon", 120, LocalDate.of(2026, 10, 27))
        )
        assertTrue(RecurringDetector.detect(txns, at(LocalDate.of(2026, 11, 1))).isEmpty())
    }

    @Test fun cancelledSubscriptionIsDropped() {
        val txns = (0..2).map { debit("Spotify", 119, LocalDate.of(2026, 1, 10).plusMonths(it.toLong())) }
        assertTrue(RecurringDetector.detect(txns, at(LocalDate.of(2026, 9, 1))).isEmpty())
    }

    @Test fun budgetUsesOwnShareAndThresholds() {
        val month = YearMonth.of(2026, 11)
        val txns = listOf(
            debit("Swiggy", 3000, LocalDate.of(2026, 11, 2), Category.FOOD),
            debit("Dinner", 2000, LocalDate.of(2026, 11, 3), Category.FOOD, split = "Rahul:100000"), // own share ₹1,000
            debit("Swiggy", 9999, LocalDate.of(2026, 10, 30), Category.FOOD) // other month
        )
        val s = BudgetMath.statuses(listOf(Budget(Category.FOOD, 500_000)), txns, month, zone).single()
        assertEquals(400_000L, s.spentPaise)
        assertEquals(listOf(80), BudgetMath.crossedThresholds(s))
    }

    @Test fun settleUpExcludesSettledEntries() {
        val txns = listOf(
            debit("Dinner", 900, LocalDate.of(2026, 11, 1), split = "Rahul:30000,Priya:30000:S"),
            debit("Cab", 400, LocalDate.of(2026, 11, 2), split = "Rahul:20000")
        )
        val b = SettleUp.balances(txns)
        assertEquals(1, b.size)
        assertEquals("Rahul", b[0].name)
        assertEquals(50_000L, b[0].netPaise)
        assertEquals("Rahul:30000,Priya:30000:S", encodeSplitInfo(parseSplitInfo("Rahul:30000,Priya:30000:S")))
    }

    @Test fun accountsGroupByBankAndLast4WithBalance() {
        val t1 = debit("Zomato", 250, LocalDate.of(2026, 11, 1)).copy(rawBody = "Rs.250.00 debited from A/c XX1234 to Zomato. Avl Bal Rs 12,000.50")
        val t2 = debit("Uber", 100, LocalDate.of(2026, 11, 2)).copy(rawBody = "Rs.100 debited from A/c XX1234. Avl Bal: INR 11,900.50")
        val acc = AccountsAnalyzer.summarize(listOf(t1, t2)).single()
        assertEquals("HDFC ••1234", acc.label)
        assertEquals(1_190_050L, acc.balancePaise)
        assertEquals(2, acc.txnCount)
    }

    @Test fun cardStatementIsParsed() {
        val body = "Your HDFC Bank Credit Card XX4321 statement is generated. Total Amt Due Rs 12,345.67, Min Amt Due Rs 620.00. Payment Due Date 05-Jan-2027."
        val bill = CardBillParser.parse("VM-HDFCBK", body, at(LocalDate.of(2026, 12, 14)), zone)
        assertNotNull(bill)
        assertEquals(1_234_567L, bill!!.amountDuePaise)
        assertEquals(62_000L, bill.minDuePaise)
        assertEquals("HDFC Card ••4321", bill.cardLabel)
        assertEquals(LocalDate.of(2027, 1, 5), java.time.Instant.ofEpochMilli(bill.dueDate).atZone(zone).toLocalDate())
    }

    @Test fun regularDebitIsNotACardBill() {
        assertNull(CardBillParser.parse("VM-HDFCBK", "Rs.250.00 spent on HDFC Credit Card XX4321 at AMAZON on 12-12-26", at(LocalDate.of(2026, 12, 12)), zone))
    }

    @Test fun goalMonthlyNeeded() {
        val now = at(LocalDate.of(2026, 12, 14))
        val deadline = at(LocalDate.of(2027, 3, 14))
        assertEquals(1_000_000L, GoalMath.monthlyNeeded(3_000_000, 0, deadline, now))
    }
}
