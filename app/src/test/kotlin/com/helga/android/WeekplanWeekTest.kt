package com.helga.android

import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.ui.weekplan.lastDetachableDay
import com.helga.android.ui.weekplan.nextDayToAppend
import com.helga.android.ui.weekplan.sameWeekdayNextWeek
import com.helga.android.ui.weekplan.weekDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

/** Welche Tage eine Woche zeigt (wochenplan A18) und wohin Verschieben zielt (A19). */
class WeekplanWeekTest {

    private val monday = LocalDate.of(2026, 12, 7)
    private fun day(date: String, appendedTo: String = "") =
        WeekplanDayEntity(id = date, planDate = date, appendedToWeek = appendedTo)
    private fun days(count: Int) = (0 until count).map { day(monday.plusDays(it.toLong()).toString()) }
    private val thisWeek = days(7)

    @Test
    fun `days of the following week stay out unless appended to this week`() {
        val candidates = thisWeek + day("2026-12-14") + day("2026-12-15") + day("")
        assertEquals(thisWeek, weekDays(monday, 7, candidates))
    }

    @Test
    fun `appended days belong to the week whose monday they name`() {
        val appended = day("2026-12-14", appendedTo = "2026-12-07")
        val appendedToNextWeek = day("2026-12-15", appendedTo = "2026-12-14")
        assertEquals(thisWeek + appended, weekDays(monday, 7, thisWeek + appended + appendedToNextWeek))
    }

    @Test
    fun `ten-day setting shows ten days without duplicates`() {
        val ten = days(10)
        val candidates = ten.take(7) + ten[7].copy(appendedToWeek = "2026-12-07") + ten.drop(8) + day("2026-12-17")
        assertEquals(candidates.take(10), weekDays(monday, 10, candidates.shuffled(Random(1))))
    }

    @Test
    fun `next day to append follows the last shown day and stops after fourteen days`() {
        assertEquals(LocalDate.of(2026, 12, 14), nextDayToAppend(monday, thisWeek))
        assertEquals(monday, nextDayToAppend(monday, emptyList()))
        assertNull(nextDayToAppend(monday, days(14)))
    }

    @Test
    fun `only the last day can be detached and only when appended to this week`() {
        val appended = day("2026-12-14", appendedTo = "2026-12-07")
        assertEquals(appended, lastDetachableDay(monday, thisWeek + appended))
        assertNull(lastDetachableDay(monday, thisWeek))
        assertNull(lastDetachableDay(monday, thisWeek + day("2026-12-14", appendedTo = "2026-11-30")))
    }

    @Test
    fun `same weekday next week crosses the year`() {
        assertEquals("2026-12-15", sameWeekdayNextWeek("2026-12-08"))
        assertEquals("2027-01-05", sameWeekdayNextWeek("2026-12-29"))
    }
}
