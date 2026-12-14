package com.smartspend.ai.ui.components

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.domain.ownSharePaise
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Short money for calendar cells: ₹850, ₹1.2k, ₹45k, ₹1.1L. */
fun compactMoney(paise: Long): String {
    val r = paise / 100.0
    return when {
        r >= 1_00_000 -> "₹" + "%.1fL".format(r / 1_00_000).replace(".0L", "L")
        r >= 10_000 -> "₹" + "%.0fk".format(r / 1000)
        r >= 1000 -> "₹" + "%.1fk".format(r / 1000).replace(".0k", "k")
        else -> "₹" + "%.0f".format(r)
    }
}

/**
 * Month grid of daily spending for one cycle (Monday first). Darker cells mean more spent.
 * Tap a day to select it.
 */
@Composable
fun SpendCalendar(
    transactions: List<Transaction>,
    cycle: YearMonth,
    selectedDay: LocalDate?,
    onSelectDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val zone = ZoneId.systemDefault()
    val start = BillingCycle.startDate(cycle)
    val end = BillingCycle.endDate(cycle)
    val perDay = remember(transactions, cycle) {
        transactions.filter { it.isSpend }
            .groupBy { Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() }
            .filterKeys { !it.isBefore(start) && !it.isAfter(end) }
            .mapValues { (_, list) -> list.sumOf { it.ownSharePaise() } }
    }
    val max = (perDay.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val today = LocalDate.now()
    val dark = com.smartspend.ai.ui.theme.isAppDark()
    val level = remember(perDay) { com.smartspend.ai.ui.theme.HeatScale.levels(perDay.values) }
    val empty = com.smartspend.ai.ui.theme.HeatScale.empty()

    val days = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()
    val leading = start.dayOfWeek.value - 1
    val cells: List<LocalDate?> = List(leading) { null } + days
    val weeks = cells.chunked(7)

    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth()) {
                java.time.DayOfWeek.entries.forEach { d ->
                    Text(
                        d.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            weeks.forEach { week ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    (0 until 7).forEach { i ->
                        val date = week.getOrNull(i)
                        Box(Modifier.weight(1f).aspectRatio(0.85f)) {
                            if (date != null) {
                                val spent = perDay[date] ?: 0L
                                val lv = level(spent)
                                val bg = if (lv == 0) empty else com.smartspend.ai.ui.theme.HeatScale.color(lv, dark)
                                val isSelected = date == selectedDay
                                val future = date.isAfter(today)
                                Column(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(bg)
                                        .then(
                                            if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp))
                                            else if (date == today) Modifier.border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                            else Modifier
                                        )
                                        .clickable(enabled = !future, role = androidx.compose.ui.semantics.Role.Button) { onSelectDay(date) }
                                        .semantics {
                                            contentDescription = date.format(DateTimeFormatter.ofPattern("d MMMM")) +
                                                if (spent > 0) tr(", spent %1\$s", compactMoney(spent)) else tr(", nothing spent")
                                        }
                                        .padding(2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    val ink = if (lv == 0) MaterialTheme.colorScheme.onSurface else com.smartspend.ai.ui.theme.HeatScale.ink(lv, dark)
                                    Text(
                                        date.dayOfMonth.toString(),
                                        fontSize = 12.sp,
                                        fontWeight = if (date == today) FontWeight.Bold else FontWeight.Normal,
                                        color = if (future) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else ink
                                    )
                                    if (spent > 0) Text(compactMoney(spent), fontSize = 9.sp, color = ink, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
            Text(
                tr("Stronger colour = more spent. Tap a day to see its transactions."),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
