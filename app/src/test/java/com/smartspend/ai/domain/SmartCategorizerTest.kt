package com.smartspend.ai.domain

import com.smartspend.ai.data.*
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SmartCategorizerTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun txn(
        id: Long,
        amountRs: Long,
        merchant: String?,
        body: String? = null,
        category: Category = Category.OTHER,
        custom: String? = null,
        card: Boolean = false,
        mode: PaymentMode = PaymentMode.UPI,
        type: TransactionType = TransactionType.DEBIT,
        hour: Int = 13
    ) = Transaction(
        id = id,
        amountPaise = amountRs * 100L,
        type = type,
        category = category,
        customCategory = custom,
        merchant = merchant,
        occurredAt = LocalDate.of(2026, 12, 10).atTime(hour, 15).atZone(zone).toInstant().toEpochMilli(),
        sender = "AD-HDFCBK",
        fingerprint = "fp_$id",
        isCreditCard = card,
        rawBody = body,
        paymentMode = mode
    )

    @Test fun qrPaymentsUseVpaRuleKeySeparately() {
        val t1 = txn(1, 50, "QR payment", "Rs 50 debited to VPA paytmqr2810050501@paytm UPI Ref 111")
        val t2 = txn(2, 80, "QR payment", "Rs 80 debited to VPA Q99887766@ybl UPI Ref 222")
        val named = txn(3, 300, "Swiggy", "Rs 300 debited to VPA swiggy@icici")

        assertEquals("vpa:paytmqr2810050501@paytm", ruleKeyFor(t1.merchant, t1.rawBody))
        assertEquals("vpa:q99887766@ybl", ruleKeyFor(t2.merchant, t2.rawBody))
        assertEquals("swiggy", ruleKeyFor(named.merchant, named.rawBody))
    }

    @Test fun suggestsPastVpaChoiceAndCustomCategoryFirst() {
        val pastTea = txn(1, 30, "QR payment", "Rs 30 debited to VPA paytmqr111@paytm", category = Category.FOOD)
        val newTea = txn(2, 40, "QR payment", "Rs 40 debited to VPA paytmqr111@paytm", category = Category.OTHER)
        val suggestions = SmartCategorizer.suggest(newTea, listOf(pastTea), customSpendNames = listOf("Chai"))

        assertTrue(suggestions.isNotEmpty())
        assertEquals(Category.FOOD, suggestions.first().category)
    }

    @Test fun suggestsMatchingCustomCategoryByKeyword() {
        val t = txn(1, 35, "Chai Point", "Rs 35 spent on card at Chai Point", category = Category.OTHER)
        val suggestions = SmartCategorizer.suggest(t, emptyList(), customSpendNames = listOf("Chai"))
        assertTrue(suggestions.any { it.customCategory == "Chai" })
    }

    @Test fun suggestsCardAndDailyHeuristicsAndListsUncategorized() {
        val uncat = txn(1, 2500, "Unknown Plaza", "Rs 2500 spent on Credit Card XX1234", card = true, mode = PaymentMode.CARD, hour = 20)
        val done = txn(2, 400, "Zomato", category = Category.FOOD)
        val suggestions = SmartCategorizer.suggest(uncat, listOf(done), zone = zone)

        assertTrue(suggestions.isNotEmpty())
        assertTrue(suggestions.none { it.category == Category.OTHER && it.customCategory == null })
        assertEquals(listOf(uncat), SmartCategorizer.uncategorizedSpends(listOf(uncat, done)))
    }
}
