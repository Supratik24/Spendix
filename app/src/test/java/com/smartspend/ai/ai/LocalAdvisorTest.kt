package com.smartspend.ai.ai

import com.smartspend.ai.data.*
import com.smartspend.ai.domain.BillingCycle
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class LocalAdvisorTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 14)
    private var seq = 0L

    private fun t(date: LocalDate, rupees: Long, merchant: String?, cat: Category, type: TransactionType = TransactionType.DEBIT, hour: Int = 13, minute: Int = 0, mode: PaymentMode? = PaymentMode.UPI) =
        Transaction(
            id = ++seq, amountPaise = rupees * 100, type = type, category = cat, merchant = merchant,
            occurredAt = date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli(),
            sender = "AD-HDFCBK", fingerprint = "f$seq", paymentMode = mode
        )

    /** Sept–Dec 2026: salary, rent, Netflix, groceries, food orders, travel; December has a food spike. */
    private fun sample(withPhone: Boolean = true): List<Transaction> {
        val out = mutableListOf<Transaction>()
        for (m in listOf(YearMonth.of(2026, 9), YearMonth.of(2026, 10), YearMonth.of(2026, 11), YearMonth.of(2026, 12))) {
            val last = if (m == YearMonth.of(2026, 12)) 14 else m.lengthOfMonth()
            out += t(m.atDay(1), 80_000, "Acme Corp Salary", Category.INCOME, TransactionType.CREDIT)
            out += t(m.atDay(2), 20_000, "Landlord Rent", Category.BILLS)
            out += t(m.atDay(5), 649, "Netflix", Category.ENTERTAINMENT)
            for (day in 1..last) {
                if (day % 3 == 0) out += t(m.atDay(day), 300, "Swiggy", Category.FOOD, hour = 20)
                if (day % 7 == 0) out += t(m.atDay(day), 1200, "Blinkit", Category.GROCERIES, hour = 18)
                if (day % 5 == 0) out += t(m.atDay(day), 250, "Uber India", Category.TRAVEL, hour = 9)
            }
        }
        // December extras: a food spike, a big phone purchase, and a double charge
        for (day in 1..14) out += t(LocalDate.of(2026, 12, day), 700, "Zomato", Category.FOOD, hour = 21)
        if (withPhone) out += t(LocalDate.of(2026, 12, 10), 35_000, "Croma", Category.SHOPPING)
        out += t(LocalDate.of(2026, 12, 12), 499, "Swiggy", Category.FOOD, hour = 22, minute = 0)
        out += t(LocalDate.of(2026, 12, 12), 499, "Swiggy", Category.FOOD, hour = 22, minute = 3)
        return out
    }

    private fun data(focus: YearMonth? = YearMonth.of(2026, 12), budget: Long? = null, withPhone: Boolean = true) = AdvisorData(
        transactions = sample(withPhone), overallBudgetPaise = budget, userName = "Supratik", focusCycle = focus, zone = zone,
        now = today.atTime(15, 0).atZone(zone).toInstant().toEpochMilli(),
    )

    @Before fun cycle() = BillingCycle.setForTest(1)

    @Test fun parsesMerchantPeriodAndIntent() {
        val q = QueryParser.parse("How much did I spend on Swiggy last month?", data(), null)
        assertEquals(Intent.SPEND, q.intent)
        assertEquals("swiggy", q.subject.merchantToken)
        assertEquals(YearMonth.of(2026, 11), q.period?.cycle)
    }

    @Test fun toleratesTyposInMerchantNames() {
        assertEquals("swiggy", QueryParser.parse("how much on swigy", data(), null).subject.merchantToken)
        assertEquals("zomato", QueryParser.parse("zomato orders this week", data(), null).subject.merchantToken)
    }

    @Test fun categoriesModesAndHindi() {
        assertEquals(Category.FOOD, QueryParser.parse("how much did I spend on food in october", data(), null).subject.category)
        assertEquals(PaymentMode.UPI, QueryParser.parse("total paid by upi", data(), null).subject.mode)
        val hi = QueryParser.parse("पिछले महीने खाने पर कितना खर्च हुआ", data(), null)
        assertEquals(Intent.SPEND, hi.intent)
        assertEquals(Category.FOOD, hi.subject.category)
        assertEquals(YearMonth.of(2026, 11), hi.period?.cycle)
        val hinglish = QueryParser.parse("pichle mahine kitna kharch hua", data(), null)
        assertEquals(Intent.SPEND, hinglish.intent)
        assertEquals(YearMonth.of(2026, 11), hinglish.period?.cycle)
    }

    @Test fun followUpsReuseTheLastQuestion() {
        val d = data()
        val first = LocalAdvisor.answer("how many times did I order from swiggy this month", d)
        assertEquals(Intent.COUNT, first.query.intent)
        val second = QueryParser.parse("and uber?", d, first.query)
        assertEquals(Intent.COUNT, second.intent)
        assertEquals("uber", second.subject.merchantToken)
        val third = QueryParser.parse("what about last month", d, second)
        assertEquals(Intent.COUNT, third.intent)
        assertEquals("uber", third.subject.merchantToken)
        assertEquals(YearMonth.of(2026, 11), third.period?.cycle)
    }

    @Test fun amountsAndMayAsAVerb() {
        val q = QueryParser.parse("can I afford 20k for a new phone?", data(), null)
        assertEquals(Intent.AFFORD, q.intent)
        assertEquals(2_000_000L, q.amountPaise)
        assertEquals(1_50_000_00L, QueryParser.parseAmount("is ₹1.5 lakh ok"))
        assertTrue(QueryParser.monthMentions("may i know my spending", today).isEmpty())
        assertEquals(listOf(YearMonth.of(2026, 5)), QueryParser.monthMentions("spending in may", today))
        assertNull(QueryParser.parseAmount("spending in 2025"))
    }

    @Test fun spendAnswerHasRealNumbers() {
        val a = LocalAdvisor.answer("how much did I spend on swiggy in november", data())
        // November: 10 orders × ₹300
        assertTrue(a.text, a.text.contains("₹3,000"))
        assertTrue(a.text, a.text.contains("10 payments"))
    }

    @Test fun comparesTwoNamedMonths() {
        val a = LocalAdvisor.answer("compare october vs november", data())
        assertEquals(Intent.COMPARE, a.query.intent)
        assertTrue(a.text, a.text.contains("in October 2026") && a.text.contains("last month"))
    }

    @Test fun findsDoubleChargeSpikeAndBigPayment() {
        val d = data()
        val f = LocalAdvisor.findings(d, Periods.ofCycle(YearMonth.of(2026, 12), today))
        assertTrue(f.joinToString { it.title }, f.any { it.title == "Possible double charge" })
        assertTrue(f.joinToString { it.title }, f.any { it.title.startsWith("Food") })
        assertTrue(f.joinToString { it.title }, f.any { it.body.contains("Croma") })
    }

    @Test fun forecastAndAfford() {
        val d = data(budget = 40_000_00)
        val f = LocalAdvisor.forecast(d)
        assertTrue(f.projected >= f.spentSoFar)
        assertEquals(17, f.daysLeft)
        // ₹40,000 budget is already blown by the ₹35,000 phone this month
        assertTrue(LocalAdvisor.answer("can I afford 500", d).text.startsWith("Not"))
        val small = LocalAdvisor.answer("can I afford 500", data(withPhone = false)).text
        assertTrue(small, small.startsWith("Yes"))
        val huge = LocalAdvisor.answer("can I buy a bike for 2 lakh", data(withPhone = false)).text
        assertTrue(huge, huge.startsWith("Not"))
    }

    @Test fun savingTipsAreSpecific() {
        val tips = LocalAdvisor.tips(data())
        assertTrue(tips.isNotEmpty())
        assertTrue(tips.joinToString { it.first }, tips.any { it.first.contains("ordered food") })
    }

    @Test fun everyKindOfQuestionGetsAnAnswer() {
        val d = data(budget = 50_000_00)
        listOf(
            "hi", "thanks", "help", "tell me a joke", "tax tips", "can I afford 15000", "will I stay within budget",
            "show my subscriptions", "anything unusual", "where can I save", "how are my goals", "make me a budget plan",
            "compare this month with last month", "which day do I spend the most", "biggest purchases this year",
            "top categories", "where did I spend the most last month", "how often do I take uber", "average daily spend",
            "how much did I earn", "show recent swiggy payments", "how much did I save last month", "summary", "how much on food",
            "asdfgh qwerty", "",
        ).forEach { q ->
            val a = LocalAdvisor.answer(q, d)
            assertTrue("empty answer for '$q'", a.text.isNotBlank())
            assertFalse("unformatted placeholder for '$q': ${a.text}", a.text.contains("%1"))
        }
        assertTrue(LocalAdvisor.insights(d).isNotEmpty())
        // All-time view and a past month work too
        assertTrue(LocalAdvisor.insights(data(focus = null)).size <= 4)
        assertTrue(LocalAdvisor.answer("summary", data(focus = YearMonth.of(2026, 10))).text.contains("October"))
    }
}
