package com.smartspend.ai.sms

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.Category.*
import com.smartspend.ai.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorizerTest {
    private fun debit(merchant: String?, body: String = "Rs 500 debited from A/c XX1234 via UPI. Not you? Call 18002586161") =
        Categorizer.classify(merchant, body, TransactionType.DEBIT)

    @Test fun picksSpecificCategories() {
        val cases = mapOf(
            "Swiggy" to FOOD, "Swiggy Instamart" to GROCERIES, "Zepto" to GROCERIES, "Amazon" to SHOPPING, "Amazon Prime" to SUBSCRIPTIONS,
            "Netflix" to SUBSCRIPTIONS, "HPCL Petrol Pump" to FUEL, "Indian Oil" to FUEL, "Uber" to TRAVEL, "IRCTC" to TRAVEL,
            "NoBroker Rent" to RENT, "BESCOM" to BILLS, "Airtel Prepaid Recharge" to BILLS, "Apollo Pharmacy" to HEALTH,
            "Naturals Salon" to PERSONAL_CARE, "Unacademy" to EDUCATION, "Urban Company" to HOUSEHOLD, "IKEA" to HOUSEHOLD,
            "LIC of India" to INSURANCE, "Star Health" to INSURANCE, "Bajaj Finserv EMI" to LOAN_EMI, "Income Tax" to TAXES,
            "Ketto" to GIFTS, "Zerodha" to INVESTMENT, "BookMyShow" to ENTERTAINMENT, "PVR Cinemas" to ENTERTAINMENT,
        )
        cases.forEach { (merchant, want) -> assertEquals(merchant, want, debit(merchant)) }
    }

    @Test fun handlesPosPrefixesAndCardUpiContext() {
        assertEquals(FOOD, debit("POSZOMATO", "Rs 400 spent on HDFC Credit Card XX1234"))
        assertEquals(FOOD, debit("VPS*SWIGGY", "ICICI Credit Card XX1234 used for Rs 350. Info: VPS*SWIGGY"))
        assertEquals(GROCERIES, debit("UPIBLINKIT", "Rs 199 spent on Credit Card XX1234 via UPI"))
        assertEquals(OTHER, debit("Shree Sai", "Rs 250 spent on SBI Credit Card XX1234 via UPI"))
    }

    @Test fun wholeWordsOnly() {
        // "ola" must not be found inside "cola", nor "lab" inside "label"
        assertEquals(OTHER, Categorizer.classify("Coca Cola Label Co", "Rs 120 spent on card XX1234", TransactionType.DEBIT))
    }

    @Test fun readsUpiHandleAndBody() {
        assertEquals(FOOD, debit(null, "Rs 349 debited from A/c XX1234 to VPA zomato.order@icici UPI Ref 123456"))
        assertEquals(CASH, debit(null, "Rs 2000 withdrawn at ATM S1AW1234 from A/c XX1234"))
        assertEquals(FEES, debit(null, "Rs 59 debited towards SMS alert charges for A/c XX1234"))
    }

    @Test fun personToPersonIsTransfer() {
        assertEquals(TRANSFER, debit("Rahul Sharma", "Rs 500 sent to rahul.s@okaxis via UPI Ref 998877"))
    }

    @Test fun credits() {
        assertEquals(INCOME, Categorizer.classify("Acme", "Salary credited Rs 80000", TransactionType.CREDIT))
        assertEquals(REFUND, Categorizer.classify("Amazon", "Refund of Rs 499 credited to A/c XX1234", TransactionType.CREDIT))
    }

    @Test fun fastEnoughForAFullInboxScan() {
        // A full SMS scan classifies thousands of messages; this used to take tens of seconds
        val body = "Rs 349 debited from A/c XX1234 to VPA someshop@icici on 12-12-26. UPI Ref 123456789. Not you? Call 18002586161"
        val start = System.nanoTime()
        repeat(5_000) { Categorizer.classify("Some Shop $it", body, TransactionType.DEBIT) }
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $ms ms", ms < 8_000)
    }

    @Test fun onlyRefinesBroadBuckets() {
        assertTrue(Categorizer.mayReplace(OTHER, FOOD))
        assertTrue(Categorizer.mayReplace(TRAVEL, FUEL))
        assertTrue(Categorizer.mayReplace(BILLS, RENT))
        assertFalse(Categorizer.mayReplace(FOOD, GROCERIES))
        assertFalse(Categorizer.mayReplace(OTHER, TRANSFER))
    }

    @Test fun everyCategoryHasAHindiLabel() {
        val hi = org.json.JSONObject(java.io.File("src/main/assets/i18n/hi.json").readText())
        val english = mapOf(PERSONAL_CARE to "Personal care", LOAN_EMI to "Loans & EMI", FEES to "Fees & charges", GIFTS to "Gifts & donations")
        Category.entries.forEach { c ->
            val key = english[c] ?: c.name.lowercase().replaceFirstChar { it.titlecase() }
            assertTrue("missing Hindi for $key", hi.has(key))
        }
    }
}
