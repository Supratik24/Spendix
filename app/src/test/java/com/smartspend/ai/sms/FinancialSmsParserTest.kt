package com.smartspend.ai.sms

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class FinancialSmsParserTest {

    @Test fun `HDFC debit via UPI with available balance`() {
        val parsed = FinancialSmsParser.parse(
            "VK-HDFCBK",
            "Update! INR 450.00 debited from HDFC Bank A/C **1234 on 25-AUG-26 to VPA swiggy@icici (UPI Ref No 423512345678). Available balance: INR 15,200.00.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(45_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.FOOD, parsed.category)
        assertEquals("Swiggy", parsed.merchant)
    }

    @Test fun `HDFC credit card spend at Amazon`() {
        val parsed = FinancialSmsParser.parse(
            "AD-HDFCBK",
            "HDFC Bank: Rs 1250.00 spent on your Credit Card ending 5678 at AMAZON INDIA on 25-AUG-26. Avl Limit: Rs 45,000.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(125_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.SHOPPING, parsed.category)
        assertEquals("Amazon", parsed.merchant)
    }

    @Test fun `HDFC credit via UPI`() {
        val parsed = FinancialSmsParser.parse(
            "VK-HDFCBK",
            "Money Transfer: Rs 2000.00 credited to HDFC Bank A/c **1234 on 25-AUG-26 by A/c linked to VPA rahul.verma@okhdfcbank.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(200_000L, parsed.amountPaise)
        assertEquals(TransactionType.CREDIT, parsed.type)
        assertEquals(Category.INCOME, parsed.category)
        assertEquals("Rahul Verma", parsed.merchant)
    }

    @Test fun `SBI UPI debit to Blinkit`() {
        val parsed = FinancialSmsParser.parse(
            "SBIBNK",
            "Dear SBI UPI User, A/C 1234 debited by Rs. 349.00 on 25Aug26 to VPA blinkit@icici (UPI Ref no 423456789012).",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(34_900L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.GROCERIES, parsed.category)
        assertEquals("Blinkit", parsed.merchant)
    }

    @Test fun `SBI ATM Cash Withdrawal`() {
        val parsed = FinancialSmsParser.parse(
            "SBIBNK",
            "INR 2000.00 withdrawn from ATM using card ending 9999 on 25-Aug-26. Avl Bal Rs 8,000.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(200_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.CASH, parsed.category)
    }

    @Test fun `ICICI Info UPI debit`() {
        val parsed = FinancialSmsParser.parse(
            "VM-ICICIB",
            "Dear Customer, your A/C XX123 is debited with INR 500.00 on 25-Aug-26. Info: UPI/423512345678/Zomato. The Available Balance is INR 23,450.00.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(50_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.FOOD, parsed.category)
        assertEquals("Zomato", parsed.merchant)
    }

    @Test fun `ICICI Salary Credit`() {
        val parsed = FinancialSmsParser.parse(
            "VM-ICICIB",
            "Dear Customer, Account XX123 has been credited with INR 65,000.00 on 25-Aug-26 by Salary. Avl Bal is INR 75,000.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(6_500_000L, parsed.amountPaise)
        assertEquals(TransactionType.CREDIT, parsed.type)
        assertEquals(Category.INCOME, parsed.category)
    }

    @Test fun `Axis Bank Uber Cab payment`() {
        val parsed = FinancialSmsParser.parse(
            "AXISBK",
            "Your A/c no. XX1234 is debited for Rs.380.00 on 25-08-2026 towards UBER. Available balance: Rs.14,200.00.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(38_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.TRAVEL, parsed.category)
        assertEquals("Uber", parsed.merchant)
    }

    @Test fun `Refund from merchant credited`() {
        val parsed = FinancialSmsParser.parse(
            "AXISBK",
            "Refund of Rs. 450.00 for order paid earlier has been credited to your card XX9999 from Swiggy.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(45_000L, parsed.amountPaise)
        assertEquals(TransactionType.CREDIT, parsed.type)
        assertEquals(Category.REFUND, parsed.category)
        assertEquals("Swiggy", parsed.merchant)
    }

    @Test fun `Kotak Electricity Bill payment`() {
        val parsed = FinancialSmsParser.parse(
            "KOTAKB",
            "Sent Rs.1,450.00 from Kotak Bank AC X1234 for BESCOM electricity bill on 25-Aug-26. UPI Ref 423512345678. Bal: Rs.12000.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(145_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.BILLS, parsed.category)
    }

    @Test fun `Investment via Zerodha`() {
        val parsed = FinancialSmsParser.parse(
            "HDFCBK",
            "Rs. 10,000.00 debited to Zerodha Broking via UPI. Ref 987654.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(1_000_000L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.INVESTMENT, parsed.category)
    }

    @Test fun `Netflix Subscription on Credit Card`() {
        val parsed = FinancialSmsParser.parse(
            "ICICIB",
            "Paid INR 649.00 on Credit Card ending 9999 for Netflix subscription. Avl Limit: Rs 90,000.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(64_900L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(Category.SUBSCRIPTIONS, parsed.category)
        assertEquals("Netflix", parsed.merchant)
        assertEquals("9999", parsed.accountSuffix)
    }

    @Test fun `Credit Card bill payment received is Credit`() {
        val parsed = FinancialSmsParser.parse(
            "HDFCBK",
            "Payment of INR 5,000.00 received towards your HDFC Bank Credit Card ending 4321 on 25-AUG-26.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(500_000L, parsed.amountPaise)
        assertEquals(TransactionType.CREDIT, parsed.type)
    }

    @Test fun `Ignores pure OTP alerts`() {
        assertNull(FinancialSmsParser.parse("VK-BANK", "Your OTP for Rs. 2,000 payment is 123456. Do not share your password.", 1_000L))
    }

    @Test fun `Fingerprint is stable across timestamp drift`() {
        val t1 = FinancialSmsParser.parse("BANK", "Rs. 100 spent at Swiggy", 1000L)
        val t2 = FinancialSmsParser.parse("BANK", "Rs. 100 spent at Swiggy", 1500L)
        assertEquals(t1?.fingerprint, t2?.fingerprint)
    }

    @Test fun `Extracts delayed SMS body date and account suffix`() {
        val zone = java.time.ZoneId.systemDefault()
        val received = java.time.LocalDate.of(2026, 8, 27).atTime(10, 0).atZone(zone).toInstant().toEpochMilli()
        val parsed = FinancialSmsParser.parse(
            "VK-HDFCBK",
            "INR 450.00 debited from HDFC Bank A/C **1234 on 25-AUG-26 to VPA swiggy@icici (UPI Ref No 423512345678).",
            received
        )
        requireNotNull(parsed)
        assertEquals("1234", parsed.accountSuffix)
        val txnDate = java.time.Instant.ofEpochMilli(parsed.occurredAt).atZone(zone).toLocalDate()
        assertEquals(java.time.LocalDate.of(2026, 8, 25), txnDate)
    }

    @Test fun `ICICI credit card has been used alert parses and categorizes`() {
        val parsed = FinancialSmsParser.parse(
            "VM-ICICIB",
            "ICICI Bank Credit Card XX1234 has been used for a transaction of INR 1,499.00 on 25-Aug-26 at AMAZON INDIA. Avl Lmt: INR 45,000.",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(149_900L, parsed.amountPaise)
        assertEquals(TransactionType.DEBIT, parsed.type)
        assertEquals(true, parsed.isCreditCard)
        assertEquals("Amazon", parsed.merchant)
        assertEquals(Category.SHOPPING, parsed.category)
    }

    @Test fun `RuPay credit card via UPI does not misclassify unknown merchant as transfer`() {
        val parsed = FinancialSmsParser.parse(
            "AD-HDFCBK",
            "INR 350.00 spent on HDFC Bank Credit Card XX4455 via UPI at Local Kirana Shop on 25-AUG-26. Avl Limit: Rs 80,000",
            1_000L
        )
        requireNotNull(parsed)
        assertEquals(true, parsed.isCreditCard)
        assertEquals(Category.GROCERIES, parsed.category)

        val unknownMerchant = FinancialSmsParser.parse(
            "AD-HDFCBK",
            "INR 220.00 spent on HDFC Bank Credit Card XX4455 via UPI at Shree Ganesh on 25-AUG-26. Avl Limit: Rs 80,000",
            1_000L
        )
        requireNotNull(unknownMerchant)
        assertEquals(true, unknownMerchant.isCreditCard)
        assertEquals(Category.OTHER, unknownMerchant.category)
    }

    @Test fun `Axis multiline ICICI on-merchant no-verb card alerts and SBI trxn parse with merchant`() {
        val axis = FinancialSmsParser.parse(
            "AX-AXISBK",
            "Spent INR 450\nAxis Bank Card no. XX1234\n25-08-26 14:22:10\nZOMATO\nAvl Limit: INR 45,000",
            1_000L
        )
        requireNotNull(axis)
        assertEquals(true, axis.isCreditCard)
        assertEquals("Zomato", axis.merchant)
        assertEquals(Category.FOOD, axis.category)

        val iciciOn = FinancialSmsParser.parse(
            "VM-ICICIB",
            "INR 450.00 spent using ICICI Bank Card XX1234 on 25-Aug-26 on SWIGGY. Avl Limit: INR 45,000.00",
            1_000L
        )
        requireNotNull(iciciOn)
        assertEquals(true, iciciOn.isCreditCard)
        assertEquals("Swiggy", iciciOn.merchant)
        assertEquals(Category.FOOD, iciciOn.category)

        val rupeeSymbol = FinancialSmsParser.parse(
            "AD-HDFCBK",
            "₹499.00 spent on your HDFC Bank Credit Card **1234 at NETFLIX on 25-AUG-26. Avl Lmt: ₹50,000",
            1_000L
        )
        requireNotNull(rupeeSymbol)
        assertEquals(49_900L, rupeeSymbol.amountPaise)
        assertEquals(true, rupeeSymbol.isCreditCard)
        assertEquals("Netflix", rupeeSymbol.merchant)
        assertEquals(Category.SUBSCRIPTIONS, rupeeSymbol.category)

        val sbiTrxn = FinancialSmsParser.parse(
            "SBICRD",
            "Trxn of INR 750.00 done on SBI Credit Card XX1234 at UBER INDIA on 25-Aug-26",
            1_000L
        )
        requireNotNull(sbiTrxn)
        assertEquals(true, sbiTrxn.isCreditCard)
        assertEquals("Uber", sbiTrxn.merchant)
        assertEquals(Category.TRAVEL, sbiTrxn.category)

        val idfcExecutedSi = FinancialSmsParser.parse(
            "AD-IDFCFB",
            "INR 2399.00 debited on your IDFC FIRST Bank Credit Card 1171 for Anthropic (SiHub ID Yn7Lc20BDC). Manage SI- https://idfcfr.in/IDFCFB/hdFQdR",
            1_000L
        )
        requireNotNull(idfcExecutedSi)
        assertEquals(239_900L, idfcExecutedSi.amountPaise)
        assertEquals(TransactionType.DEBIT, idfcExecutedSi.type)
        assertEquals(true, idfcExecutedSi.isCreditCard)
        assertEquals("1171", idfcExecutedSi.accountSuffix)
        assertEquals("Anthropic", idfcExecutedSi.merchant)
        assertEquals(Category.SUBSCRIPTIONS, idfcExecutedSi.category)

        // Cancelled / failed / promo / verb-less card alerts must NEVER count as transactions
        assertNull(FinancialSmsParser.parse(
            "AD-IDFCFB",
            "Your SiHub ID Yn7Lc20BDC of INR 2399.00 for Anthropic on your IDFC FIRST Bank Credit Card 1171 is cancelled. Manage SI- https://idfcfr.in/IDFCFB/hdFQdR",
            1_000L
        ))
        assertNull(FinancialSmsParser.parse(
            "AD-HDFCBK",
            "Transaction declined: INR 1,500.00 on your HDFC Credit Card XX1234 at AMAZON due to limit.",
            1_000L
        ))
        assertNull(FinancialSmsParser.parse("AD-HDFCBK", "Spend Rs 5,000 on your HDFC Credit Card XX1234 to win a voucher", 1_000L))
        assertNull(FinancialSmsParser.parse("AD-HDFCBK", "Annual fee of Rs 500 waived on your HDFC Credit Card ending 1234", 1_000L))

        // Actual refund for a cancelled order MUST still parse as a CREDIT refund
        val refundCancelled = FinancialSmsParser.parse(
            "AD-IDFCFB",
            "Refund of Rs. 500.00 for your cancelled order has been credited to your Credit Card 1171 from Swiggy.",
            1_000L
        )
        requireNotNull(refundCancelled)
        assertEquals(TransactionType.CREDIT, refundCancelled.type)
        assertEquals(Category.REFUND, refundCancelled.category)
        assertEquals("Swiggy", refundCancelled.merchant)
    }

    @Test fun `Real IDFC FIRST credit card SMS with Zero Forex Markup, PYU, PNB, Avbl Limit, and space dates`() {
        val zone = java.time.ZoneId.systemDefault()
        val dec15 = java.time.LocalDate.of(2026, 12, 15).atTime(18, 29).atZone(zone).toInstant().toEpochMilli()

        val decathlon = FinancialSmsParser.parse(
            "AD-IDFCFB",
            "Transaction Successful! INR 348.00 spent on your IDFC FIRST Bank Credit Card ending XX1171 at DECATHLON SPORTS INDIA on 15 DEC 2026 at 09:40 AM. Avbl Limit: INR 14150.82. If not done by you, call 180010888 for dispute or to block your card SMS CCBLOCK 1171 to 5676732. Enjoy Zero Forex Markup on all international transactions.",
            dec15
        )
        requireNotNull(decathlon)
        assertEquals(34_800L, decathlon.amountPaise)
        assertEquals(TransactionType.DEBIT, decathlon.type)
        assertEquals(true, decathlon.isCreditCard)
        assertEquals("1171", decathlon.accountSuffix)
        assertEquals("Decathlon", decathlon.merchant)
        assertEquals(Category.SHOPPING, decathlon.category)
        val dt1 = java.time.Instant.ofEpochMilli(decathlon.occurredAt).atZone(zone)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 15, 9, 40), dt1.toLocalDateTime())

        val myntra = FinancialSmsParser.parse(
            "AD-IDFCFB",
            "Happy Shopping! INR 325.00 spent on your IDFC FIRST Bank Credit Card ending XX1171 at PYU*MYNTRA DESIGNS PRI on 10 DEC 2026 at 10:34 AM. Avbl Limit: INR 14787.76. If not done by you, call 180010888 for dispute or to block your card SMS CCBLOCK 1171 to 5676732. Enjoy Zero Forex Markup on all international transactions.",
            dec15
        )
        requireNotNull(myntra)
        assertEquals(32_500L, myntra.amountPaise)
        assertEquals(true, myntra.isCreditCard)
        assertEquals("1171", myntra.accountSuffix)
        assertEquals("Myntra", myntra.merchant)
        assertEquals(Category.SHOPPING, myntra.category)

        val irctc = FinancialSmsParser.parse(
            "AD-IDFCFB",
            "Safe Travels! INR 4259.45 spent on your IDFC FIRST Bank Credit Card ending XX1171 at PNB*IRCTC Ticketing on 03 DEC 2026 at 10:23 AM. Avbl Limit: INR 10650.09. If not done by you, call 180010888 for dispute or to block your card SMS CCBLOCK 1171 to 5676732. Enjoy Zero Forex Markup on all international transactions.",
            dec15
        )
        requireNotNull(irctc)
        assertEquals(425_945L, irctc.amountPaise)
        assertEquals(true, irctc.isCreditCard)
        assertEquals("1171", irctc.accountSuffix)
        assertEquals("IRCTC", irctc.merchant)
        assertEquals(Category.TRAVEL, irctc.category)

        val sep27 = java.time.LocalDate.of(2026, 9, 27).atTime(21, 20).atZone(zone).toInstant().toEpochMilli()
        val bigMarket = FinancialSmsParser.parse(
            "AD-IDFCFB",
            "All Stocked Up! INR 100.00 spent on your IDFC FIRST Bank Credit Card ending XX0830 at THE BIG MARKET COUNTER5 on 27 SEP 2026 at 09:19 PM Avbl Limit: INR 12667.45 If not done by you, call 180010888 for dispute or to block your card SMS CCBLOCK 0830 to 5676732",
            sep27
        )
        requireNotNull(bigMarket)
        assertEquals(10_000L, bigMarket.amountPaise)
        assertEquals(true, bigMarket.isCreditCard)
        assertEquals("0830", bigMarket.accountSuffix)
        assertEquals("The Big Market Counter5", bigMarket.merchant)
        assertEquals(Category.GROCERIES, bigMarket.category)

        // Pure promo with Zero Forex Markup (no spend verb) must still be ignored
        assertNull(FinancialSmsParser.parse(
            "AD-IDFCFB",
            "Get your IDFC FIRST Credit Card! Enjoy Zero Forex Markup on all international transactions!",
            dec15
        ))
    }
}
