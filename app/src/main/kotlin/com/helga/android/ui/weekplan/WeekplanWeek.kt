package com.helga.android.ui.weekplan

import com.helga.android.data.local.entity.WeekplanDayEntity
import java.time.LocalDate

/*
 * Welche Tage zu einer Woche gehören (wochenplan A18) — reine Funktionen ohne Room. Eine Woche
 * zeigt ihre eigenen Tage ab Montag (Zeitraum 7/10/14) plus die Tage, die mit „+ Tag" an genau
 * diese Woche angehängt wurden. Tage der Folgewoche tauchen nie von selbst auf.
 */

/** Höchstzahl Tage einer Woche ab Montag (Deckel für „+ Tag"). */
const val MAX_WEEK_DAYS = 14

private fun dateOf(day: WeekplanDayEntity): LocalDate? =
    runCatching { LocalDate.parse(day.planDate) }.getOrNull()

/**
 * Die Tage der Woche, die mit [monday] beginnt: alle aus [candidates] mit
 * `monday <= planDate < monday + planDays` und alle, die an diese Woche angehängt wurden —
 * nie vor [monday], nie nach `monday + MAX_WEEK_DAYS - 1`. Nach Datum sortiert, ohne Doppelte.
 */
fun weekDays(monday: LocalDate, planDays: Int, candidates: List<WeekplanDayEntity>): List<WeekplanDayEntity> {
    val baseEnd = monday.plusDays(planDays.toLong())
    val hardEnd = monday.plusDays(MAX_WEEK_DAYS.toLong())
    return candidates
        .mapNotNull { day -> dateOf(day)?.let { date -> date to day } }
        .filter { (date, day) ->
            date >= monday && date < hardEnd &&
                (date < baseEnd || day.appendedToWeek == monday.toString())
        }
        .sortedBy { (date, _) -> date }
        .map { (_, day) -> day }
}

/**
 * Der Tag, den „+ Tag" als Nächstes anhängt: der Tag nach dem spätesten gezeigten (ohne Tage:
 * [monday]); `null`, wenn die Woche schon [MAX_WEEK_DAYS] Tage ab [monday] hat.
 */
fun nextDayToAppend(monday: LocalDate, shown: List<WeekplanDayEntity>): LocalDate? {
    val last = shown.mapNotNull { dateOf(it) }.maxOrNull()
    val next = last?.plusDays(1) ?: monday
    return next.takeIf { it < monday.plusDays(MAX_WEEK_DAYS.toLong()) }
}

/**
 * Der Tag, den „Tag abhängen" entfernt: der späteste gezeigte, aber nur wenn er an diese
 * Woche angehängt wurde. Nur am Ende abhängen hält die Woche lückenlos.
 */
fun lastDetachableDay(monday: LocalDate, shown: List<WeekplanDayEntity>): WeekplanDayEntity? =
    shown
        .mapNotNull { day -> dateOf(day)?.let { date -> date to day } }
        .maxByOrNull { (date, _) -> date }
        ?.second
        ?.takeIf { it.appendedToWeek == monday.toString() }

/** Derselbe Wochentag der nächsten Woche als ISO-Datum (wochenplan A19). */
fun sameWeekdayNextWeek(planDate: String): String = LocalDate.parse(planDate).plusWeeks(1).toString()
