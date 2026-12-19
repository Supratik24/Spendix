package com.smartspend.ai.domain

import com.smartspend.ai.data.*
import com.smartspend.ai.ui.model.AdvancedFilter
import com.smartspend.ai.ui.model.SortOrder
import com.smartspend.ai.ui.model.SpendUiState
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class TransfersTest {
    private val zone = ZoneId.systemDefault()
    private fun at(date: LocalDate, hour: Int = 10) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
    private var seq = 0L
    private fun sms(
        type: TransactionType, rupees: Long, body: String, sender: String = "AD-HDFCBK",
        date: LocalDate = LocalDate.of(2026, 12, 5), hour: Int = 10, merchant: String? = null,
        card: Boolean = false, ref: String? = null
    ) = Transaction(
        id = ++seq, amountPaise = rupees * 100, type = type, category = Category.OTHER, merchant = merchant,
        occurredAt = at(date, hour), source = TransactionSource.SMS, sender = sender, fingerprint = "f$seq",
        rawBody = body, isCreditCard = card, refId = ref
    )

    @After fun resetPolicyAndCycle() {
        BillingCycle.setForTest(1)
        ExpensePolicy.setForTest(false)
    }

    @Test fun paymentModeIsInferredFromSms() {
        assertEquals(PaymentMode.UPI, PaymentModes.infer(sms(TransactionType.DEBIT, 100, "Rs 100 debited from A/c XX1234 to VPA swiggy@icici UPI Ref 1234")))
        assertEquals(PaymentMode.ATM, PaymentModes.infer(sms(TransactionType.DEBIT, 2000, "Rs.2000 withdrawn at ATM from A/c XX1234")))
        assertEquals(PaymentMode.CARD, PaymentModes.infer(sms(TransactionType.DEBIT, 500, "Rs 500 spent on HDFC Bank Credit Card XX9999 at AMAZON", card = true)))
        assertEquals(PaymentMode.NETBANKING, PaymentModes.infer(sms(TransactionType.DEBIT, 5000, "Rs 5000 debited from A/c XX1234 via NEFT to RAHUL")))
    }

    @Test fun atmWithdrawalAndCardBillPaymentAreTransfers() {
        val atm = sms(TransactionType.DEBIT, 2000, "Rs.2000 withdrawn at ATM from A/c XX1234")
        val billPaid = sms(TransactionType.DEBIT, 15000, "Rs 15000 debited from A/c XX1234 towards payment of your ICICI Bank Credit Card bill", hour = 11)
        val billAck = sms(TransactionType.CREDIT, 15000, "Payment of Rs 15,000 received towards your ICICI Bank Credit Card XX4444", sender = "AD-ICICIB", card = true, hour = 12)
        val food = sms(TransactionType.DEBIT, 300, "Rs 300 debited from A/c XX1234 to VPA zomato@hdfc", hour = 13)
        val cardSpend = sms(TransactionType.DEBIT, 649, "Paid INR 649.00 on Credit Card ending 9999 for Netflix subscription", card = true, hour = 14)
        val cardSpend2 = sms(TransactionType.DEBIT, 1200, "Payment of Rs 1200 done on your HDFC Bank Credit Card ending 5678 at SWIGGY", card = true, hour = 15)

        val foundWithCardExpenses = TransferDetector.detect(listOf(atm, billPaid, billAck, food, cardSpend, cardSpend2), includeCardSpendsInExpenses = true)
        assertEquals(setOf(atm.id, billPaid.id, billAck.id), foundWithCardExpenses)

        val foundBankOnly = TransferDetector.detect(listOf(atm, billPaid, billAck, food, cardSpend, cardSpend2), includeCardSpendsInExpenses = false)
        assertEquals(setOf(atm.id, billAck.id), foundBankOnly)
    }

    @Test fun creditCardExcludedFromExpensesByDefaultButIncludedInListAndAccounts() {
        val month = YearMonth.of(2026, 12)
        val bankFood = sms(TransactionType.DEBIT, 300, "Rs 300 debited from A/c XX1234 to VPA zomato@hdfc", merchant = "Zomato", card = false)
            .copy(category = Category.FOOD)
        val cardShop = sms(TransactionType.DEBIT, 1250, "Rs 1250 spent on HDFC Credit Card XX5678 at AMAZON", merchant = "Amazon", card = true)
            .copy(category = Category.SHOPPING)
        val salary = sms(TransactionType.CREDIT, 50000, "Salary of Rs 50000 credited to A/c XX1234", card = false)

        ExpensePolicy.setForTest(false)
        val bankOnly = SpendUiState(transactions = listOf(bankFood, cardShop, salary), selectedMonth = month, includeCreditCardInExpenses = false)
        assertEquals(3, bankOnly.filteredTransactions.size)
        assertEquals(30_000L, bankOnly.spentPaise)
        assertEquals(125_000L, bankOnly.creditCardSpentPaise)
        assertEquals(listOf(Category.FOOD to 30_000L), bankOnly.spendingByCategory)
        assertEquals(listOf(Category.SHOPPING to 125_000L), bankOnly.cardSpendingByCategory)
        assertEquals(listOf(Category.SHOPPING to 125_000L, Category.FOOD to 30_000L), bankOnly.combinedSpendingByCategory)
        assertEquals(155_000L, bankOnly.combinedCategorizedSpend)
        val accounts = AccountsAnalyzer.summarize(listOf(bankFood, cardShop))
        assertEquals(125_000L, accounts.first { it.isCard }.spentPaise)

        ExpensePolicy.setForTest(true)
        val withCard = bankOnly.copy(includeCreditCardInExpenses = true)
        assertEquals(155_000L, withCard.spentPaise)
        assertEquals(listOf(Category.SHOPPING to 125_000L, Category.FOOD to 30_000L), withCard.spendingByCategory)
    }

    @Test fun matchingDebitAndCreditBetweenOwnAccountsAreTransfers() {
        val out = sms(TransactionType.DEBIT, 10000, "Rs 10000 debited from A/c XX1234 IMPS to SUPRATIK", date = LocalDate.of(2026, 12, 5))
        val into = sms(TransactionType.CREDIT, 10000, "Rs 10000 credited to A/c XX5678 by IMPS", sender = "VM-SBIINB", date = LocalDate.of(2026, 12, 6))
        val salary = sms(TransactionType.CREDIT, 10000, "Salary of Rs 10000 credited to A/c XX5678", sender = "VM-SBIINB", date = LocalDate.of(2026, 12, 5), hour = 9)
        val found = TransferDetector.detect(listOf(salary, out, into))
        assertEquals(setOf(out.id, into.id), found)
    }

    @Test fun sameAmountIntoSameAccountIsNotATransfer() {
        // Paying someone and getting the same amount back into the same account is not a self-transfer
        val out = sms(TransactionType.DEBIT, 500, "Rs 500 debited from A/c XX1234 to VPA rahul@okaxis")
        val back = sms(TransactionType.CREDIT, 500, "Rs 500 credited to A/c XX1234 from VPA rahul@okaxis", hour = 15)
        assertTrue(TransferDetector.detect(listOf(out, back)).isEmpty())
    }

    @Test fun transfersAreLeftOutOfTotals() {
        val month = YearMonth.of(2026, 12)
        val atm = sms(TransactionType.DEBIT, 2000, "ATM").copy(isTransfer = true)
        val food = sms(TransactionType.DEBIT, 300, "food")
        val salary = sms(TransactionType.CREDIT, 50000, "salary")
        val moveIn = sms(TransactionType.CREDIT, 10000, "own").copy(isTransfer = true)
        val state = SpendUiState(transactions = listOf(atm, food, salary, moveIn), selectedMonth = month)
        assertEquals(30000L, state.spentPaise)
        assertEquals(5000000L, state.earnedPaise)
        assertEquals(listOf(Category.OTHER to 30000L), state.spendingByCategory)
    }

    @Test fun cashWalletTracksWithdrawalsAndCashSpends() {
        val atm = sms(TransactionType.DEBIT, 2000, "Rs.2000 withdrawn at ATM from A/c XX1234").copy(isTransfer = true)
        val chai = Transaction(id = 99, amountPaise = 5000, type = TransactionType.DEBIT, category = Category.FOOD, merchant = "Chai",
            occurredAt = at(LocalDate.of(2026, 12, 6)), source = TransactionSource.MANUAL, sender = null, fingerprint = "m1", paymentMode = PaymentMode.CASH)
        val w = CashWallet.summarize(listOf(atm, chai))
        assertEquals(200000L, w.withdrawnPaise)
        assertEquals(5000L, w.spentPaise)
        assertEquals(195000L, w.balancePaise)
    }

    @Test fun billingCycleStartingOn25th() {
        BillingCycle.setForTest(25)
        assertEquals(YearMonth.of(2026, 12), BillingCycle.cycleOf(LocalDate.of(2026, 12, 25)))
        assertEquals(YearMonth.of(2026, 12), BillingCycle.cycleOf(LocalDate.of(2027, 1, 24)))
        assertEquals(YearMonth.of(2027, 1), BillingCycle.cycleOf(LocalDate.of(2027, 1, 25)))
        assertEquals(YearMonth.of(2026, 11), BillingCycle.cycleOf(LocalDate.of(2026, 12, 10)))
        assertEquals(LocalDate.of(2027, 1, 24), BillingCycle.endDate(YearMonth.of(2026, 12)))
        assertEquals(31, BillingCycle.length(YearMonth.of(2026, 12)))
        assertEquals(1, BillingCycle.dayIndex(LocalDate.of(2026, 12, 25), YearMonth.of(2026, 12)))

        // The state's month list follows the cycle too
        val early = sms(TransactionType.DEBIT, 100, "x", date = LocalDate.of(2026, 12, 10))
        val late = sms(TransactionType.DEBIT, 200, "y", date = LocalDate.of(2026, 12, 26))
        val state = SpendUiState(transactions = listOf(early, late), selectedMonth = YearMonth.of(2026, 12))
        assertEquals(listOf(late.id), state.monthTransactions.map { it.id })
    }

    @Test fun calendarCycleIsUnchanged() {
        BillingCycle.setForTest(1)
        assertEquals(YearMonth.of(2026, 12), BillingCycle.cycleOf(LocalDate.of(2026, 12, 1)))
        assertEquals(YearMonth.of(2026, 11), BillingCycle.cycleOf(LocalDate.of(2026, 11, 30)))
        assertEquals(LocalDate.of(2026, 12, 31), BillingCycle.endDate(YearMonth.of(2026, 12)))
    }

    @Test fun advancedFiltersAndSorting() {
        val a = sms(TransactionType.DEBIT, 100, "Rs 100 to VPA a@ybl UPI", date = LocalDate.of(2026, 12, 1)).copy(paymentMode = PaymentMode.UPI, tags = "trip")
        val b = sms(TransactionType.DEBIT, 900, "card", date = LocalDate.of(2026, 12, 2)).copy(paymentMode = PaymentMode.CARD)
        val c = sms(TransactionType.DEBIT, 500, "atm", date = LocalDate.of(2026, 11, 2)).copy(paymentMode = PaymentMode.ATM, isTransfer = true)
        val base = SpendUiState(transactions = listOf(a, b, c), selectedMonth = YearMonth.of(2026, 12))

        assertEquals(listOf(b.id, a.id), base.filteredTransactions.map { it.id })
        assertEquals(listOf(a.id), base.copy(advancedFilter = AdvancedFilter(paymentModes = setOf(PaymentMode.UPI))).filteredTransactions.map { it.id })
        assertEquals(listOf(a.id), base.copy(advancedFilter = AdvancedFilter(tags = setOf("trip"))).filteredTransactions.map { it.id })
        assertEquals(listOf(b.id), base.copy(advancedFilter = AdvancedFilter(minPaise = 50000)).filteredTransactions.map { it.id })
        assertEquals(listOf(a.id, b.id), base.copy(advancedFilter = AdvancedFilter(sort = SortOrder.LOWEST)).filteredTransactions.map { it.id })
        // A date range ignores the month picker
        val range = AdvancedFilter(fromDate = LocalDate.of(2026, 11, 1), toDate = LocalDate.of(2026, 12, 31))
        assertEquals(3, base.copy(advancedFilter = range).filteredTransactions.size)
        assertEquals(2, base.copy(advancedFilter = range.copy(showTransfers = false)).filteredTransactions.size)
    }
}
