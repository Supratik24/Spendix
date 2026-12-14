package com.smartspend.ai.ui.screens

import com.smartspend.ai.ui.theme.appear
import com.smartspend.ai.ui.theme.pressScale

import com.smartspend.ai.i18n.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.smartspend.ai.data.Transaction
import com.smartspend.ai.data.isIncome
import com.smartspend.ai.data.isSpend
import com.smartspend.ai.domain.BillingCycle
import com.smartspend.ai.domain.ownSharePaise
import com.smartspend.ai.domain.yearMonth
import com.smartspend.ai.ui.components.formatMoney
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected

// Categorical slots 1 (blue) and 2 (orange) from the validated reference palette, per mode.
private data class ChartColors(val series1: Color, val series2: Color, val grid: Color, val seqLow: Color, val seqHigh: Color)

@Composable
private fun chartColors(): ChartColors {
    val dark = com.smartspend.ai.ui.theme.isAppDark()
    return if (dark) ChartColors(
        series1 = Color(0xFF338CED), series2 = Color(0xFFE76624),
        grid = Color(0xFF383838), seqLow = Color(0xFF0E3D7E), seqHigh = Color(0xFF84B9F3)
    ) else ChartColors(
        series1 = Color(0xFF257DE0), series2 = Color(0xFFF47230),
        grid = Color(0xFFEFEFEF), seqLow = Color(0xFFCCE3FD), seqHigh = Color(0xFF1757AC)
    )
}

@Composable
private fun ChartCard(title: String, subtitle: String?, content: @Composable ColumnScope.() -> Unit) {
    Card(border = com.smartspend.ai.ui.theme.glassBorder(), 
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.appear().fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun Legend(vararg items: Pair<String, Color>) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
                Spacer(Modifier.width(6.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Grouped bars: spent vs received for the last 6 months. Tap a month to read its values. */
@Composable
fun MonthComparisonChart(transactions: List<Transaction>) {
    val c = chartColors()
    val months = remember { (5 downTo 0).map { com.smartspend.ai.domain.BillingCycle.current().minusMonths(it.toLong()) } }
    val data = remember(transactions) {
        val byMonth = transactions.groupBy { it.yearMonth() }
        months.map { m ->
            val list = byMonth[m].orEmpty()
            Triple(m,
                list.filter { it.isSpend }.sumOf { it.ownSharePaise() },
                list.filter { it.isIncome }.sumOf { it.ownSharePaise() })
        }
    }
    if (data.all { it.second == 0L && it.third == 0L }) return
    var selected by remember { mutableStateOf(data.size - 1) }
    val max = data.maxOf { maxOf(it.second, it.third) }.coerceAtLeast(1L)

    ChartCard(tr("Last 6 months"), tr("Spent vs received")) {
        Legend(tr("Spent") to c.series1, tr("Received") to c.series2)
        Spacer(Modifier.height(10.dp))
        val summary = tr("Spent and received, last 6 months: %1\$s", data.joinToString("; ") { (m, s, r) ->
            tr("%1\$s spent ₹%2\$s, received ₹%3\$s", m.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()), formatMoney(s), formatMoney(r)) })
        val grow = com.smartspend.ai.ui.theme.animatedFraction(1f, 1100)
        Canvas(
            Modifier.fillMaxWidth().height(150.dp).semantics { contentDescription = summary }.pointerInput(data) {
                detectTapGestures { pos -> selected = (pos.x / (size.width / data.size)).toInt().coerceIn(0, data.size - 1) }
            }
        ) {
            val slot = size.width / data.size
            val barW = (slot * 0.28f).coerceAtMost(18.dp.toPx())
            val gap = 2.dp.toPx()
            // recessive baseline
            drawLine(c.grid, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            data.forEachIndexed { i, (_, spent, received) ->
                val cx = slot * i + slot / 2
                if (i == selected) drawRoundRect(c.grid.copy(alpha = 0.6f), Offset(slot * i + 2.dp.toPx(), 0f), Size(slot - 4.dp.toPx(), size.height), CornerRadius(8.dp.toPx()))
                listOf(spent to c.series1, received to c.series2).forEachIndexed { k, (v, color) ->
                    if (v <= 0) return@forEachIndexed
                    // Each month's bars rise a moment after the one before
                    val t = ((grow * (data.size + 2) - i) / 3f).coerceIn(0f, 1f)
                    val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                    val h = (v.toFloat() / max) * (size.height - 4.dp.toPx()) * eased
                    if (h < 0.5f) return@forEachIndexed
                    val x = if (k == 0) cx - barW - gap / 2 else cx + gap / 2
                    // rounded top, square at baseline
                    drawRoundRect(color, Offset(x, size.height - h), Size(barW, h), CornerRadius(4.dp.toPx()))
                    drawRect(color, Offset(x, size.height - minOf(h, 4.dp.toPx())), Size(barW, minOf(h, 4.dp.toPx())))
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            data.forEach { (m, _, _) ->
                Text(
                    m.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
        val (m, spent, received) = data[selected]
        Spacer(Modifier.height(8.dp))
        Text(
            tr("%1\$s: spent ₹%2\$s · received ₹%3\$s", m.month.getDisplayName(TextStyle.FULL, Locale.getDefault()), formatMoney(spent), formatMoney(received)) +
                (data.getOrNull(selected - 1)?.second?.takeIf { it > 0 }?.let { prev ->
                    val pct = ((spent - prev) * 100 / prev).toInt()
                    tr(" · %1\$s%2\$s%% spend vs previous month", if (pct >= 0) "+" else "", pct)
                } ?: ""),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** Running total of spending through the month, compared with the month before. */
@Composable
fun CumulativeTrendChart(transactions: List<Transaction>, month: YearMonth) {
    val c = chartColors()
    val zone = ZoneId.systemDefault()
    val prev = month.minusMonths(1)
    fun cumulative(m: YearMonth): List<Long> {
        val perDay = LongArray(BillingCycle.length(m))
        transactions.filter { it.isSpend && it.yearMonth(zone) == m }.forEach {
            val idx = BillingCycle.dayIndex(Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate(), m) - 1
            if (idx in perDay.indices) perDay[idx] += it.ownSharePaise()
        }
        var run = 0L
        return perDay.map { run += it; run }
    }
    val current = remember(transactions, month) { cumulative(month) }
    val previous = remember(transactions, month) { cumulative(prev) }
    val today = LocalDate.now()
    val lastDay = if (month == BillingCycle.current()) BillingCycle.dayIndex(today, month) else BillingCycle.length(month)
    val shownCurrent = current.take(lastDay)
    if (shownCurrent.lastOrNull() ?: 0L == 0L && previous.last() == 0L) return
    val max = maxOf(shownCurrent.maxOrNull() ?: 0L, previous.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val days = maxOf(current.size, previous.size)
    var selectedDay by remember(month) { mutableStateOf(lastDay) }

    ChartCard(tr("Spending pace"), tr("Running total, this month vs last")) {
        Legend(tr("This month") to c.series1, tr("Last month") to c.series2)
        Spacer(Modifier.height(10.dp))
        val summary = tr("By day %1\$s you have spent ₹%2\$s this month. Last month by the same day: ₹%3\$s.",
            lastDay, formatMoney(shownCurrent.lastOrNull() ?: 0L), formatMoney(previous.getOrNull(lastDay - 1) ?: previous.lastOrNull() ?: 0L))
        val draw = com.smartspend.ai.ui.theme.animatedFraction(1f, 1200)
        Canvas(
            Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = summary }.pointerInput(days) {
                detectTapGestures { pos -> selectedDay = ((pos.x / size.width) * (days - 1)).toInt().plus(1).coerceIn(1, days) }
            }
        ) {
            fun pt(i: Int, v: Long) = Offset(size.width * i / (days - 1).coerceAtLeast(1), size.height - (v.toFloat() / max) * size.height * 0.95f)
            listOf(0.5f, 1f).forEach { f ->
                val y = size.height - size.height * 0.95f * f
                drawLine(c.grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
            }
            fun line(values: List<Long>, color: Color, dashed: Boolean) {
                if (values.isEmpty()) return
                // Drawn from the left as the chart comes in
                val upto = (values.size - 1) * draw
                val path = Path().apply {
                    values.forEachIndexed { i, v ->
                        if (i > upto + 1) return@forEachIndexed
                        var p = pt(i, v)
                        if (i > upto && i > 0) { val a = pt(i - 1, values[i - 1]); val f = upto - (i - 1); p = Offset(a.x + (p.x - a.x) * f, a.y + (p.y - a.y) * f) }
                        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                }
                drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round,
                    pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())) else null))
            }
            line(previous, c.series2, dashed = true)
            line(shownCurrent, c.series1, dashed = false)
            // crosshair + markers at the selected day
            val x = size.width * (selectedDay - 1) / (days - 1).coerceAtLeast(1)
            drawLine(c.grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.dp.toPx())
            if (draw >= 0.99f) {
                previous.getOrNull(selectedDay - 1)?.let { drawCircle(c.series2, 4.dp.toPx(), pt(selectedDay - 1, it)) }
                shownCurrent.getOrNull(selectedDay - 1)?.let { drawCircle(c.series1, 4.dp.toPx(), pt(selectedDay - 1, it)) }
            }
        }
        Spacer(Modifier.height(8.dp))
        val cur = shownCurrent.getOrNull(selectedDay - 1)
        val pr = previous.getOrNull(selectedDay - 1)
        Text(
            tr("By %1\$s (day %2\$s): ", BillingCycle.startDate(month).plusDays(selectedDay - 1L).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")), selectedDay) + listOfNotNull(
                cur?.let { tr("₹%1\$s this month", formatMoney(it)) },
                pr?.let { tr("₹%1\$s last month", formatMoney(it)) }
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** Calendar heatmap: darker = more spent that day. Tap a day for its total. */
@Composable
fun SpendingHeatmap(transactions: List<Transaction>, month: YearMonth) {
    val c = chartColors()
    val zone = ZoneId.systemDefault()
    val perDay = remember(transactions, month) {
        val arr = LongArray(BillingCycle.length(month))
        transactions.filter { it.isSpend && it.yearMonth(zone) == month }.forEach {
            val idx = BillingCycle.dayIndex(Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate(), month) - 1
            if (idx in arr.indices) arr[idx] += it.ownSharePaise()
        }
        arr
    }
    if (perDay.all { it == 0L }) return
    val max = perDay.max().coerceAtLeast(1L)
    val cycleStart = BillingCycle.startDate(month)
    val offset = cycleStart.dayOfWeek.value - 1 // Monday first
    val weeks = (offset + perDay.size + 6) / 7
    var selected by remember(month) { mutableStateOf<Int?>(null) }
    val empty = com.smartspend.ai.ui.theme.HeatScale.empty()
    val dark = com.smartspend.ai.ui.theme.isAppDark()
    val level = remember(perDay) { com.smartspend.ai.ui.theme.HeatScale.levels(perDay.toList()) }
    val ring = MaterialTheme.colorScheme.onSurface

    ChartCard(tr("Daily spending map"), tr("Stronger colour = more spent that day")) {
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        Spacer(Modifier.height(4.dp))
        val busiestDay = perDay.indices.maxBy { perDay[it] }
        val summary = tr("Daily spending map. Spending on %1\$s of %2\$s days. Busiest: %3\$s, ₹%4\$s.",
            perDay.count { it > 0 }, perDay.size,
            cycleStart.plusDays(busiestDay.toLong()).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM")), formatMoney(perDay[busiestDay]))
        val pop = com.smartspend.ai.ui.theme.animatedFraction(1f, 1000)
        Canvas(
            Modifier.fillMaxWidth().height((weeks * 36).dp).semantics { contentDescription = summary }.pointerInput(month) {
                detectTapGestures { pos ->
                    val col = (pos.x / (size.width / 7f)).toInt()
                    val row = (pos.y / (size.height / weeks.toFloat())).toInt()
                    val day = row * 7 + col - offset + 1
                    selected = day.takeIf { it in 1..perDay.size }
                }
            }
        ) {
            val cw = size.width / 7f
            val ch = size.height / weeks
            val gap = 2.dp.toPx()
            for (d in perDay.indices) {
                val idx = d + offset
                val col = idx % 7
                val row = idx / 7
                val v = perDay[d]
                val lv = level(v)
                val color = if (lv == 0) empty else com.smartspend.ai.ui.theme.HeatScale.color(lv, dark)
                // Cells pop in along the diagonal
                val t = ((pop * (weeks + 7 + 3) - (row + col)) / 3f).coerceIn(0f, 1f)
                if (t <= 0f) continue
                val sc = 0.6f + 0.4f * (1f - (1f - t) * (1f - t))
                val w = (cw - 2 * gap) * sc; val hh = (ch - 2 * gap) * sc
                val ox = col * cw + gap + (cw - 2 * gap - w) / 2; val oy = row * ch + gap + (ch - 2 * gap - hh) / 2
                drawRoundRect(color.copy(alpha = color.alpha * t), Offset(ox, oy), Size(w, hh), CornerRadius(6.dp.toPx()))
                if (selected == d + 1) {
                    drawRoundRect(ring, Offset(col * cw + gap, row * ch + gap), Size(cw - 2 * gap, ch - 2 * gap), CornerRadius(6.dp.toPx()), style = Stroke(2.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Less"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            (1..4).forEach {
                Box(Modifier.padding(horizontal = 1.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(com.smartspend.ai.ui.theme.HeatScale.color(it, dark)))
            }
            Spacer(Modifier.width(6.dp))
            Text(tr("More"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            val busiest = perDay.indices.maxBy { perDay[it] }
            Text(
                selected?.let { "${cycleStart.plusDays(it - 1L).format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))}: ₹${formatMoney(perDay[it - 1])}" }
                    ?: tr("Busiest: %1\$s · ₹%2\$s", cycleStart.plusDays(busiest.toLong()).format(java.time.format.DateTimeFormatter.ofPattern("d MMM")), formatMoney(perDay[busiest])),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
