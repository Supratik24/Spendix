package com.smartspend.ai.ui.components

import com.smartspend.ai.i18n.tr

import com.smartspend.ai.data.Category
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatMoney(paise: Long): String {
    val formatter = NumberFormat.getNumberInstance(Locale("en", "IN"))
    formatter.minimumFractionDigits = 0
    formatter.maximumFractionDigits = 2
    return formatter.format(paise / 100.0)
}

fun formatDate(time: Long): String {
    return SimpleDateFormat("d MMM, h:mm a", Locale("en", "IN")).format(Date(time))
}

fun formatShortDate(time: Long): String {
    return SimpleDateFormat("d MMM", Locale("en", "IN")).format(Date(time))
}

fun Category.label(): String = tr(
    when (this) {
        Category.PERSONAL_CARE -> "Personal care"
        Category.LOAN_EMI -> "Loans & EMI"
        Category.FEES -> "Fees & charges"
        Category.GIFTS -> "Gifts & donations"
        else -> name.lowercase().replaceFirstChar { it.titlecase() }
    }
)

/** "USD 25.50" for transactions entered in a foreign currency, else null. */
fun formatOriginalAmount(t: com.smartspend.ai.data.Transaction): String? {
    val cur = t.originalCurrency ?: return null
    val minor = t.originalAmountMinor ?: return null
    val f = NumberFormat.getNumberInstance(Locale.US).apply { minimumFractionDigits = 0; maximumFractionDigits = 2 }
    return "$cur ${f.format(minor / 100.0)}"
}
