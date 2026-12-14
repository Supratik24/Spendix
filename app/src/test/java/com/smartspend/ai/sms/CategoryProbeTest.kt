package com.smartspend.ai.sms

import com.smartspend.ai.data.Category
import org.junit.Assert.assertTrue
import org.junit.Test

/** Typical Indian bank / UPI / card SMS for shopping apps: the shop and category must come out right. */
class CategoryProbeTest {
    val samples = listOf(
        "Rs.499.00 debited from A/c XX1234 on 12-12-26 to VPA meesho.payu@hdfcbank. UPI Ref 432112345678. Not you? Call 18002586161",
        "INR 1,299.00 spent on HDFC Bank Card x1234 at AMAZONPAYINDIAPVT on 2026-12-12:10:11:12. Avl Lmt: INR 50,000",
        "Sent Rs.799.00 From HDFC Bank A/C *1234 To MYNTRA DESIGNS PVT LTD On 12/12/26 Ref 433212345678 Not You? Call 18002586161",
        "Rs.2499.00 debited from A/c XX1234 to VPA ajio.rzp@icici on 12-12-26 UPI Ref 433212345679",
        "Dear Customer, Rs.1499.00 debited from a/c **1234 on 12-Dec-26 trf to FLIPKART INTERNET Refno 433212345670",
        "Rs.320.00 debited from A/c XX1234 on 12-12-26 to VPA zomato.payu@axisbank UPI Ref 433212345671",
        "Txn of INR 3,450.00 done on Axis Bank Credit Card XX12 at NYKAA E RETAIL on 12-12-26. Avl Lmt INR 40,000",
        "Rs.649.00 debited from A/c XX1234 to VPA decathlonsports@hdfcbank on 12-12-26 UPI Ref 433212345672",
        "Rs.412.00 debited from A/c XX1234 to VPA swiggystores@icici on 12-12-26 UPI Ref 433212345673",
        "Rs.150.00 debited from A/c XX1234 to VPA blinkitjkb.rzp@mairtel on 12-12-26 UPI Ref 433212345674",
        "Rs.250.00 debited from A/c XX1234 to VPA paytmqr281005050101abcd@paytm on 12-12-26 UPI Ref 433212345675",
        "Rs.500.00 debited from A/c XX1234 to VPA 9876543210@ybl on 12-12-26 UPI Ref 433212345676",
        "Rs.1999.00 debited from A/c XX1234 to VPA lenskartsolutions@axisbank on 12-12-26 UPI Ref 433212345677",
        "Rs.899.00 debited from A/c XX1234 to VPA amazonpay@apl on 12-12-26 UPI Ref 433212345680",
        "Rs.1,250.00 debited from A/c XX1234 on 12-12-26. Info: UPI/P2M/433212345681/FIRSTCRY COM",
        "Rs.349.00 debited from A/c XX1234 to VPA zeptomarketplace@ybl on 12-12-26 UPI Ref 433212345682",
        "Rs.230.00 debited from A/c XX1234 to VPA uberindia@axisbank on 12-12-26 UPI Ref 433212345683",
        "Rs.199.00 debited from A/c XX1234 to VPA netflixupi.payu@hdfcbank on 12-12-26 UPI Ref 433212345684",
        "Rs.799.00 debited from A/c XX1234 to VPA Q123456789@ybl on 12-12-26 UPI Ref 433212345685",
        "Rs.2,100.00 debited from A/c XX1234 to VPA bharatpe.9000123456@fbpe on 12-12-26 UPI Ref 433212345686",
        "Rs.499.00 debited from A/c XX1234 to VPA shopsy.payu@axisbank on 12-12-26 UPI Ref 433212345687",
        "Rs.1,099.00 debited from A/c XX1234 to VPA cashfree.purplle@yesbank on 12-12-26 UPI Ref 433212345688",
        "Rs.2,999.00 spent on ICICI Bank Card XX1234 on 12-Dec-26 at RELIANCE RETAIL LT. Avl Limit: INR 20,000",
        "Rs.640.00 spent on SBI Credit Card ending 1234 at BIGBASKET on 12/12/26",
    )

    private val expected = listOf(
        "Meesho" to Category.SHOPPING,
        "Amazon" to Category.SHOPPING,
        "Myntra" to Category.SHOPPING,
        "Ajio" to Category.SHOPPING,
        "Flipkart" to Category.SHOPPING,
        "Zomato" to Category.FOOD,
        "Nykaa" to Category.PERSONAL_CARE,
        "Decathlon" to Category.SHOPPING,
        "Swiggy Instamart" to Category.GROCERIES,
        "Blinkit" to Category.GROCERIES,
        "QR payment" to Category.OTHER,
        null to Category.TRANSFER,
        "Lenskart" to Category.SHOPPING,
        "Amazon" to Category.SHOPPING,
        "FirstCry" to Category.SHOPPING,
        "Zepto" to Category.GROCERIES,
        "Uber" to Category.TRAVEL,
        "Netflix" to Category.SUBSCRIPTIONS,
        "QR payment" to Category.OTHER,
        "QR payment" to Category.OTHER,
        "Shopsy" to Category.SHOPPING,
        "Purplle" to Category.PERSONAL_CARE,
        "Reliance Retail" to Category.SHOPPING,
        "BigBasket" to Category.GROCERIES
    )

    @Test fun shoppingSmsGetTheRightShopAndCategory() {
        val wrong = samples.mapIndexedNotNull { i, s ->
            val t = FinancialSmsParser.parse("AX-HDFCBK", s, 1_765_500_000_000L + i * 1000L)
            val (m, c) = expected[i]
            if (t == null || t.merchant != m || t.category != c) "#${i + 1}: got ${t?.merchant}/${t?.category}, want $m/$c" else null
        }
        assertTrue(wrong.joinToString("\n"), wrong.isEmpty())
    }
}
