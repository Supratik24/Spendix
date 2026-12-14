package com.smartspend.ai.domain

import com.smartspend.ai.data.Category
import com.smartspend.ai.data.SplitEntry
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.TransactionSource
import com.smartspend.ai.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitGroupsTest {
    private var nextId = 1L
    private fun txn(split: String?, at: Long, amount: Long = 100_00, type: TransactionType = TransactionType.DEBIT) = Transaction(
        id = nextId++, amountPaise = amount, type = type, merchant = "Shop", category = Category.FOOD,
        occurredAt = at, source = TransactionSource.MANUAL, sender = null, fingerprint = "f$at", splitInfo = split
    )

    @Test fun samePeopleShareOneGroup() {
        val txns = listOf(
            txn("Rahul:5000", 1), txn("rahul :3000", 2),           // same person, written differently
            txn("Priya:2000,Rahul:2000", 3), txn("Rahul:1000,Priya:1000:S", 4), // same pair, any order
            txn(null, 5),
        )
        val groups = SplitGroups.build(txns)
        assertEquals(2, groups.size)
        val solo = groups.first { it.names.size == 1 }
        assertEquals(2, solo.transactions.size)
        assertEquals(8000L, solo.owesYouPaise)
        val pair = groups.first { it.names.size == 2 }
        assertEquals(2, pair.transactions.size)
        assertEquals(5000L, pair.owesYouPaise)   // Priya's 1000 on the last one is settled
    }

    @Test fun settledGroupsSortLast() {
        val groups = SplitGroups.build(listOf(txn("Amit:500:S", 10), txn("Neha:500", 1)))
        assertEquals("neha", groups.first().key)
        assertTrue(groups.last().settled)
    }

    @Test fun newNamesSnapToHowTheyWereWrittenBefore() {
        val existing = listOf(txn("Rahul Sharma:500", 1))
        val out = SplitGroups.canonicalize(listOf(SplitEntry("rahul  sharma ", 700), SplitEntry("Neha", 700), SplitEntry("NEHA", 1)), existing)
        assertEquals(listOf("Rahul Sharma", "Neha"), out.map { it.name })
        assertEquals(SplitGroups.keyOf(listOf("Rahul Sharma")), SplitGroups.keyOf(listOf(" rahul sharma")))
    }
}
