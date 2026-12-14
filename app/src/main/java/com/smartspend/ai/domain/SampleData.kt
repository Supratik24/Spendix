package com.smartspend.ai.domain

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.PaymentMode
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionSource
import com.smartspend.ai.data.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * About two months of believable spending, so a new user can look around the app before
 * allowing SMS access. Every row's fingerprint starts with "sample|", so it can all be removed.
 */
object SampleData {
    fun build(now: Long, zone: ZoneId = ZoneId.systemDefault()): List<Transaction> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val out = mutableListOf<Transaction>()
        var n = 0
        fun add(date: LocalDate, rupees: Long, merchant: String, cat: Category, type: TransactionType = TransactionType.DEBIT, mode: PaymentMode = PaymentMode.UPI, hour: Int = 13) {
            if (date.isAfter(today)) return
            out += Transaction(
                amountPaise = rupees * 100, type = type, category = cat, merchant = merchant,
                occurredAt = date.atTime(hour, (n * 7) % 60).atZone(zone).toInstant().toEpochMilli(),
                source = TransactionSource.MANUAL, sender = null, fingerprint = "sample|${n++}",
                paymentMode = mode, notes = "Sample data"
            )
        }
        val start = today.minusDays(62)
        var d = start
        var i = 0
        while (!d.isAfter(today)) {
            if (d.dayOfMonth == 1) {
                add(d, 85_000, "Acme Technologies Salary", Category.INCOME, TransactionType.CREDIT, PaymentMode.NETBANKING, 9)
                add(d, 22_000, "NoBroker Rent", Category.RENT, mode = PaymentMode.NETBANKING, hour = 10)
            }
            if (d.dayOfMonth == 5) { add(d, 649, "Netflix", Category.SUBSCRIPTIONS, mode = PaymentMode.CARD); add(d, 119, "Spotify", Category.SUBSCRIPTIONS, mode = PaymentMode.CARD) }
            if (d.dayOfMonth == 7) add(d, 1_840, "BESCOM Electricity", Category.BILLS)
            if (d.dayOfMonth == 10) add(d, 5_000, "Groww Mutual Fund SIP", Category.INVESTMENT, mode = PaymentMode.NETBANKING)
            if (d.dayOfMonth == 12) add(d, 399, "Airtel Prepaid Recharge", Category.BILLS)
            if (i % 3 == 0) add(d, listOf(289L, 412L, 356L, 520L)[i % 4], if (i % 2 == 0) "Swiggy" else "Zomato", Category.FOOD, hour = 21)
            if (i % 4 == 1) add(d, listOf(640L, 1_120L, 890L)[i % 3], if (i % 8 == 1) "Blinkit" else "Zepto", Category.GROCERIES, hour = 19)
            if (i % 2 == 0 && d.dayOfWeek.value <= 5) add(d, listOf(186L, 240L, 212L)[i % 3], "Uber", Category.TRAVEL, hour = 9)
            if (i % 6 == 2) add(d, 60, "Chai Point", Category.FOOD, TransactionType.DEBIT, PaymentMode.CASH, 17)
            if (i % 11 == 3) add(d, 2_100, "HP Petrol Pump", Category.FUEL, mode = PaymentMode.CARD, hour = 18)
            if (i % 15 == 6) add(d, listOf(1_499L, 2_999L, 899L)[i % 3], if (i % 2 == 0) "Myntra" else "Amazon", Category.SHOPPING, mode = PaymentMode.CARD, hour = 22)
            if (i % 20 == 9) add(d, 1_200, "Cult Fit", Category.HEALTH, mode = PaymentMode.CARD)
            if (i % 25 == 12) add(d, 760, "PVR Cinemas", Category.ENTERTAINMENT, mode = PaymentMode.CARD, hour = 20)
            d = d.plusDays(1); i++
        }
        // A returned order, refunded a few days later
        start.plusDays(20).let { add(it, 2_499, "Myntra", Category.SHOPPING, mode = PaymentMode.CARD); add(it.plusDays(6), 2_499, "Myntra", Category.REFUND, TransactionType.CREDIT, PaymentMode.CARD) }
        add(start.plusDays(30), 12_000, "LIC of India", Category.INSURANCE, mode = PaymentMode.NETBANKING)
        add(today.minusDays(2), 2_000, "ATM Withdrawal", Category.CASH, mode = PaymentMode.ATM, hour = 11)
        return out
    }
}
