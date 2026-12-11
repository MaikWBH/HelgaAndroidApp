package com.helga.android.data.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Ergebniszeile der „gekocht“-Abfragen; `date` als ISO `yyyy-MM-dd`. */
data class RecipeDate(val recipeId: String, val date: String)

data class CookedStat(val lastCooked: LocalDate, val count: Int)

sealed interface CookedAgo {
    data object Today : CookedAgo
    data object Yesterday : CookedAgo
    data class Days(val n: Int) : CookedAgo
    data class Weeks(val n: Int) : CookedAgo
    data class Months(val n: Int) : CookedAgo
}

sealed interface CookedLine {
    data object Never : CookedLine
    data class Last(val ago: CookedAgo, val count: Int) : CookedLine
}

/** Vereinigt beide Quellen; je Rezept und Datum zählt ein Eintrag, unlesbare Datumstexte fallen weg. */
fun cookedStats(planned: List<RecipeDate>, confirmed: List<RecipeDate>): Map<String, CookedStat> =
    (planned + confirmed)
        .mapNotNull { row -> runCatching { LocalDate.parse(row.date) }.getOrNull()?.let { row.recipeId to it } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, dates) -> dates.distinct().let { CookedStat(it.max(), it.size) } }

fun cookedAgo(lastCooked: LocalDate, today: LocalDate): CookedAgo {
    val days = ChronoUnit.DAYS.between(lastCooked, today).toInt()
    return when {
        days <= 0 -> CookedAgo.Today
        days == 1 -> CookedAgo.Yesterday
        days < 14 -> CookedAgo.Days(days)
        days < 63 -> CookedAgo.Weeks(days / 7)
        else -> CookedAgo.Months(days / 30)
    }
}

fun cookedLine(stat: CookedStat?, today: LocalDate): CookedLine =
    if (stat == null) CookedLine.Never else CookedLine.Last(cookedAgo(stat.lastCooked, today), stat.count)
