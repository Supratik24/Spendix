package com.smartspend.ai.domain

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ExtrasTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 14)
    private val now = today.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
    private var seq = 0L
    private fun t(date: LocalDate, rupees: Long, merchant: String?, cat: Category, type: TransactionType = TransactionType.DEBIT, tags: String? = null, body: String? = null) =
        Transaction(
            id = ++seq, amountPaise = rupees * 100, type = type, category = cat, merchant = merchant,
            occurredAt = date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli(),
            sender = "AD-HDFCBK", fingerprint = "f$seq", tags = tags, rawBody = body
        )

    @Before fun cycle() = BillingCycle.setForTest(1)

    @Test fun refundLinksToMatchingPurchase() {
        val shoes = t(today.minusDays(10), 2_999, "Myntra", Category.SHOPPING)
        val other = t(today.minusDays(5), 500, "Myntra", Category.SHOPPING)
        val refund = t(today.minusDays(2), 2_999, "MYNTRA DESIGNS", Category.REFUND, TransactionType.CREDIT)
        val stray = t(today.minusDays(1), 100, "Swiggy", Category.REFUND, TransactionType.CREDIT)
        val links = RefundLinker.link(listOf(shoes, other, refund, stray))
        assertEquals(shoes.id, links[refund.id])
        assertNull(links[stray.id])
    }

    @Test fun refundNeedsEarlierPurchase() {
        val refund = t(today.minusDays(10), 500, "Amazon", Category.REFUND, TransactionType.CREDIT)
        val later = t(today.minusDays(2), 500, "Amazon", Category.SHOPPING)
        assertTrue(RefundLinker.link(listOf(refund, later)).isEmpty())
    }

    @Test fun taxSectionsForTheFinancialYear() {
        val txns = listOf(
            t(LocalDate.of(2026, 5, 3), 24_000, "LIC of India", Category.INSURANCE),
            t(LocalDate.of(2026, 6, 1), 18_000, "Star Health", Category.INSURANCE),
            t(LocalDate.of(2026, 7, 1), 50_000, "Zerodha", Category.INVESTMENT, body = "ELSS tax saver SIP"),
            t(LocalDate.of(2026, 8, 1), 2_000, "Ketto", Category.GIFTS),
            t(LocalDate.of(2026, 9, 1), 5_000, "Someone", Category.OTHER, tags = "80CCD"),
            t(LocalDate.of(2026, 2, 1), 9_999, "LIC of India", Category.INSURANCE), // last financial year
        )
        val s = TaxHelper.summarize(txns, today, zone)
        assertEquals(LocalDate.of(2026, 4, 1), s.fyStart)
        assertEquals(74_000_00L, s.total(TaxSection.S80C))
        assertEquals(18_000_00L, s.total(TaxSection.S80D))
        assertEquals(2_000_00L, s.total(TaxSection.S80G))
        assertEquals(5_000_00L, s.total(TaxSection.S80CCD))
    }

    @Test fun safeToSpendFromBudget() {
        val txns = listOf(
            t(today.withDayOfMonth(2), 6_000, "Big Bazaar", Category.GROCERIES),
            t(today, 400, "Swiggy", Category.FOOD),
        )
        val s = SafeToSpendCalc.compute(txns, 30_000_00L, today, zone, now)!!
        assertEquals(SafeBasis.BUDGET, s.basis)
        assertEquals(18, s.daysLeft)                // 14th..31st
        assertEquals(24_000_00L / 18, s.dailyPaise) // (30k - 6k) over 18 days
        assertEquals(24_000_00L / 18 - 400_00L, s.leftTodayPaise)
    }

    @Test fun safeToSpendNeedsBudgetOrIncome() {
        assertNull(SafeToSpendCalc.compute(listOf(t(today, 100, "Cafe", Category.FOOD)), null, today, zone, now))
        val withSalary = listOf(t(today.withDayOfMonth(1), 50_000, "Acme Salary", Category.INCOME, TransactionType.CREDIT))
        assertEquals(SafeBasis.INCOME, SafeToSpendCalc.compute(withSalary, null, today, zone, now)!!.basis)
    }

    @Test fun yearReviewTotals() {
        val txns = listOf(
            t(LocalDate.of(2026, 3, 5), 1_000, "Swiggy", Category.FOOD),
            t(LocalDate.of(2026, 3, 9), 3_000, "Swiggy", Category.FOOD),
            t(LocalDate.of(2026, 7, 1), 20_000, "Croma", Category.SHOPPING),
            t(LocalDate.of(2026, 1, 1), 80_000, "Acme", Category.INCOME, TransactionType.CREDIT),
            t(LocalDate.of(2025, 12, 31), 9_000, "Old", Category.OTHER),
        )
        val r = YearReviewBuilder.build(txns, 2026, today, zone)
        assertEquals(24_000_00L, r.spentPaise)
        assertEquals(80_000_00L, r.earnedPaise)
        assertEquals(java.time.YearMonth.of(2026, 7), r.biggestMonth!!.first)
        assertEquals("Croma", r.topMerchants.first().first)
        assertEquals(2, r.topMerchants.first { it.first == "Swiggy" }.third)
        assertEquals(listOf(2026, 2025), YearReviewBuilder.years(txns, zone))
    }

    @Test fun challengeIsLostOnFirstDelivery() {
        val c = Challenge(ChallengeType.NO_DELIVERY, today.minusDays(5), 7)
        val clean = listOf(t(today.minusDays(3), 300, "Big Bazaar", Category.GROCERIES))
        assertEquals(ChallengeState.ACTIVE, Challenges.progress(c, clean, today, zone).state)
        val broken = clean + t(today.minusDays(1), 450, "Swiggy", Category.FOOD)
        val p = Challenges.progress(c, broken, today, zone)
        assertEquals(ChallengeState.LOST, p.state)
        assertEquals(today.minusDays(1), p.brokenOn)
        assertEquals(ChallengeState.WON, Challenges.progress(c, clean, today.plusDays(5), zone).state)
    }

    @Test fun dailyLimitChallengeAndStreak() {
        val txns = listOf(
            t(today.minusDays(4), 900, "Cafe", Category.FOOD),
            t(today.minusDays(3), 100, "Cafe", Category.FOOD),
            t(today.minusDays(1), 200, "Cafe", Category.FOOD),
        )
        val p = Challenges.progress(Challenge(ChallengeType.DAILY_LIMIT, today.minusDays(4), 7, 500_00L), txns, today, zone)
        assertEquals(ChallengeState.LOST, p.state)
        val s = Streaks.underLimit(txns, 500_00L, today, zone)
        assertEquals(4, s.current) // 3 days ago through today
        assertEquals(4, s.best)
    }

    @Test fun subscriptionYearlyCostAndPriceRise() {
        val txns = (0..4).map { i -> t(today.minusMonths(4L - i).withDayOfMonth(5), if (i < 4) 649 else 799, "Netflix", Category.SUBSCRIPTIONS) }
        val subs = Subscriptions.list(txns, now)
        assertEquals(1, subs.size)
        assertTrue(subs[0].priceRise)
        assertTrue(subs[0].yearlyPaise in 7_000_00L..8_500_00L)
    }

    @Test fun merchantStats() {
        val txns = listOf(
            t(today.minusDays(20), 300, "Swiggy", Category.FOOD),
            t(today.minusDays(10), 500, "SWIGGY LIMITED", Category.FOOD),
            t(today.minusDays(5), 1_000, "Big Bazaar", Category.GROCERIES),
        )
        val m = MerchantAnalyzer.of("Swiggy", txns, today, zone)
        assertEquals(2, m.visits)
        assertEquals(800_00L, m.totalPaise)
        assertEquals(10, m.averageGapDays)
        assertEquals(44, m.shareOfSpendPercent)
    }

    @Test fun plainWordsSearch() {
        val txns = listOf(t(today.minusDays(3), 300, "Swiggy", Category.FOOD))
        val f = SmartSearch.parse("food over 500 last month", txns, zone, now)
        assertEquals(Category.FOOD, f.category)
        assertEquals(500_00L, f.minPaise)
        assertEquals(LocalDate.of(2026, 11, 1), f.from)
        assertEquals("", f.leftoverText)
        val g = SmartSearch.parse("swiggy under 1k this week", txns, zone, now)
        assertEquals("swiggy", g.merchant)
        assertEquals(1_000_00L, g.maxPaise)
        assertNotNull(g.from)
        val plain = SmartSearch.parse("chai", txns, zone, now)
        assertTrue(!plain.isStructured)
        assertEquals("chai", plain.leftoverText)
    }
}
