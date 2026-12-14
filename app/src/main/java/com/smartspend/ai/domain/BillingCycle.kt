package com.smartspend.ai.domain

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The user's "month". With start day 1 it is the calendar month. With start day 25, the month
 * labelled December runs from 25 Dec to 24 Jan (labelled by the month it starts in).
 */
object BillingCycle {
    const val PREF_KEY = "cycle_start_day"

    @Volatile var startDay: Int = 1
        private set

    fun load(context: Context) {
        startDay = context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).getInt(PREF_KEY, 1).coerceIn(1, 28)
    }

    fun save(context: Context, day: Int) {
        startDay = day.coerceIn(1, 28)
        context.getSharedPreferences("spendix_prefs", Context.MODE_PRIVATE).edit().putInt(PREF_KEY, startDay).apply()
    }

    /** For tests. */
    internal fun setForTest(day: Int) { startDay = day }

    fun cycleOf(date: LocalDate, start: Int = startDay): YearMonth {
        val ym = YearMonth.from(date)
        return if (date.dayOfMonth >= start) ym else ym.minusMonths(1)
    }

    fun cycleOf(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): YearMonth =
        cycleOf(Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate())

    fun current(): YearMonth = cycleOf(LocalDate.now())

    fun startDate(cycle: YearMonth, start: Int = startDay): LocalDate = cycle.atDay(start)
    fun endDate(cycle: YearMonth, start: Int = startDay): LocalDate = startDate(cycle.plusMonths(1), start).minusDays(1)
    fun length(cycle: YearMonth): Int = (endDate(cycle).toEpochDay() - startDate(cycle).toEpochDay() + 1).toInt()

    /** 1-based day number inside the cycle. */
    fun dayIndex(date: LocalDate, cycle: YearMonth): Int = (date.toEpochDay() - startDate(cycle).toEpochDay()).toInt() + 1

    /** Days left in the current cycle including today. */
    fun daysLeft(cycle: YearMonth = current()): Int =
        (endDate(cycle).toEpochDay() - LocalDate.now().toEpochDay() + 1).toInt().coerceAtLeast(1)

    /** "December 2026", or "25 Dec – 24 Jan" when the cycle doesn't start on the 1st. */
    fun label(cycle: YearMonth, pattern: String = "MMMM yyyy"): String =
        if (startDay == 1) cycle.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        else {
            val f = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())
            "${startDate(cycle).format(f)} – ${endDate(cycle).format(f)}"
        }
}
