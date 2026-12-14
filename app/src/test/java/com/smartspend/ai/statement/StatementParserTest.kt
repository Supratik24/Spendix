package com.smartspend.ai.statement

import com.smartspend.ai.data.TransactionType
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class StatementParserTest {

    @Test fun hdfcStyleCsvWithPreambleAndSeparateColumns() {
        val csv = """
            HDFC BANK Ltd.
            Account No : 50100123451234
            Statement From : 01/11/26 To : 30/11/26

            Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
            01/11/26,UPI-SWIGGY-swiggy@icici-ICIC0DC0099-430512345678-Payment,0000430512345678,01/11/26,450.00,,"52,550.00"
            03/11/26,"NEFT CR-ACME CORP PVT LTD-SALARY NOV",N307260012,03/11/26,,"85,000.00","1,37,550.00"
            05/11/26,ATW-416021XXXXXX1234-S1ANBG11-BANGALORE,0000000000,05/11/26,"2,000.00",,"1,35,550.00"
        """.trimIndent()
        val p = StatementParser.parseCsv(csv)
        assertEquals("HDFC", p.bank)
        assertEquals("1234", p.accountLast4)
        assertEquals(3, p.rows.size)
        val (swiggy, salary, atm) = p.rows
        assertEquals(LocalDate.of(2026, 11, 1), swiggy.date)
        assertEquals(TransactionType.DEBIT, swiggy.type)
        assertEquals(45_000L, swiggy.amountPaise)
        assertEquals(5_255_000L, swiggy.balancePaise)
        assertEquals("Swiggy", StatementParser.merchantFrom(swiggy.description))
        assertEquals(TransactionType.CREDIT, salary.type)
        assertEquals(8_500_000L, salary.amountPaise)
        assertEquals(TransactionType.DEBIT, atm.type)
    }

    @Test fun amountColumnWithDrCrMarker() {
        val csv = """
            Txn Date;Description;Amount;Dr/Cr;Balance
            12-Dec-2026;BY TRANSFER-UPI/CR/634512/RAHUL KUMAR/SBIN/rahul@oksbi;500.00;CR;10500.00
            13-Dec-2026;TO TRANSFER-UPI/DR/634999/ZOMATO/HDFC/zomato@hdfc;320.50;DR;10179.50
        """.trimIndent()
        val p = StatementParser.parseCsv(csv)
        assertEquals(2, p.rows.size)
        assertEquals(TransactionType.CREDIT, p.rows[0].type)
        assertEquals(TransactionType.DEBIT, p.rows[1].type)
        assertEquals(32_050L, p.rows[1].amountPaise)
        assertEquals("Rahul Kumar", StatementParser.merchantFrom(p.rows[0].description))
        assertEquals("Zomato", StatementParser.merchantFrom(p.rows[1].description))
    }

    @Test fun pdfTextUsesBalanceToTellDebitFromCredit() {
        val text = """
            STATE BANK OF INDIA
            Account Number : 00000031234567890
            Opening Balance 10,000.00
            Date Description Debit Credit Balance
            01 Dec 2026 UPI/DR/412345/BLINKIT/YESB 1,250.00 8,750.00
            02 Dec 2026 UPI/CR/412399/ANITA SHARMA 3,000.00 11,750.00
            02 Dec 2026 NACH DR HDFC LIFE
            INSURANCE PREMIUM 2,500.00 9,250.00
            Page 1 of 3
        """.trimIndent()
        val p = StatementParser.parsePdfText(text)
        assertEquals("SBI", p.bank)
        assertEquals("7890", p.accountLast4)
        assertEquals(3, p.rows.size)
        assertEquals(TransactionType.DEBIT, p.rows[0].type)
        assertEquals(125_000L, p.rows[0].amountPaise)
        assertEquals(TransactionType.CREDIT, p.rows[1].type)
        assertEquals(TransactionType.DEBIT, p.rows[2].type)
        assertEquals(250_000L, p.rows[2].amountPaise)
        assertTrue(p.rows[2].description.contains("HDFC LIFE"))
        assertEquals("Blinkit", StatementParser.merchantFrom(p.rows[0].description))
    }

    @Test fun datesInCommonIndianFormats() {
        assertEquals(LocalDate.of(2026, 12, 5), StatementParser.parseDate("05/12/2026"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementParser.parseDate("05/12/26"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementParser.parseDate("05-Dec-2026"))
        assertEquals(LocalDate.of(2026, 9, 5), StatementParser.parseDate("5 Sept 2026"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementParser.parseDate("2026-12-05"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementParser.parseDate("05.12.2026 10:42"))
        assertNull(StatementParser.parseDate("Opening balance"))
    }

    @Test fun notAStatement() {
        val p = StatementParser.parseCsv("name,age\nRahul,30")
        assertTrue(p.rows.isEmpty())
        assertTrue(p.warnings.isNotEmpty())
    }
}
