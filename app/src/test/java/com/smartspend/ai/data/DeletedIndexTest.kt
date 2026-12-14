package com.smartspend.ai.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeletedIndexTest {
    private fun t(fp: String, ref: String?, amount: Long, at: Long) = Transaction(
        amountPaise = amount, type = TransactionType.DEBIT, category = Category.FOOD, merchant = "Swiggy",
        occurredAt = at, sender = "AD-HDFCBK", fingerprint = fp, refId = ref
    )

    private val at = 1_765_000_000_000L
    private val index = DeletedIndex(listOf(t("fp1", "UPI123", 34_900, at).toDeleted()))

    @Test fun sameSmsIsSkipped() = assertTrue(index.matches(t("fp1", null, 1, 0)))
    @Test fun sameReferenceFromAnotherSenderIsSkipped() = assertTrue(index.matches(t("other", "UPI123", 34_900, at + 3_600_000)))
    @Test fun sameAmountSameMinuteIsSkipped() = assertTrue(index.matches(t("other", null, 34_900, at + 20_000)))
    @Test fun differentPaymentIsKept() {
        assertFalse(index.matches(t("other", null, 34_900, at + 3_600_000)))
        assertFalse(index.matches(t("other", "UPI999", 50_000, at)))
    }
}
