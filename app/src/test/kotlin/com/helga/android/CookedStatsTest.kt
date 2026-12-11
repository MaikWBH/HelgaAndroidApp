package com.helga.android

import com.helga.android.data.local.dao.RecipeHistoryDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.model.CookedAgo
import com.helga.android.data.model.CookedLine
import com.helga.android.data.model.CookedStat
import com.helga.android.data.model.RecipeDate
import com.helga.android.data.model.cookedAgo
import com.helga.android.data.model.cookedLine
import com.helga.android.data.model.cookedStats
import com.helga.android.data.repository.CookedStatsRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CookedStatsTest {

    private val today = LocalDate.of(2026, 12, 11)

    @Test fun `plan and confirmation on the same day count once`() {
        val stats = cookedStats(
            planned = listOf(RecipeDate("r1", "2026-12-01")),
            confirmed = listOf(RecipeDate("r1", "2026-12-01"), RecipeDate("r1", "2026-12-08")),
        )
        assertEquals(CookedStat(LocalDate.of(2026, 12, 8), count = 2), stats["r1"])
    }

    @Test fun `unreadable dates are skipped`() {
        val planned = listOf(RecipeDate("r1", ""), RecipeDate("r1", "2026-13-40"), RecipeDate("r1", "2026-12-01"))
        val stats = cookedStats(planned, confirmed = emptyList())
        assertEquals(CookedStat(LocalDate.of(2026, 12, 1), count = 1), stats["r1"])
        assertNull(stats["r2"])
    }

    @Test fun `age follows the thresholds`() {
        mapOf(
            0L to CookedAgo.Today, -2L to CookedAgo.Today, 1L to CookedAgo.Yesterday,
            2L to CookedAgo.Days(2), 13L to CookedAgo.Days(13), 14L to CookedAgo.Weeks(2),
            62L to CookedAgo.Weeks(8), 63L to CookedAgo.Months(2), 365L to CookedAgo.Months(12),
        ).forEach { (daysAgo, ago) -> assertEquals("$daysAgo", ago, cookedAgo(today.minusDays(daysAgo), today)) }
    }

    @Test fun `never cooked recipes say so`() {
        assertEquals(CookedLine.Never, cookedLine(null, today))
        assertEquals(CookedLine.Last(CookedAgo.Weeks(3), 7), cookedLine(CookedStat(today.minusDays(21), 7), today))
    }

    @Test fun `today's plan does not count yet, skipped and deleted days never`() {
        val sql = querySource("data/local/dao/WeekplanDao.kt", "observePastPlannedDates")
        listOf("wd.planDate < :today", "wd.deleted = 0", "wr.deleted = 0", "wd.isSkipped = 0").forEach { assertTrue(it, it in sql) }
    }

    @Test fun `only confirmed cooking up to today counts`() {
        val sql = querySource("data/local/dao/RecipeHistoryDao.kt", "observeConfirmedCookDates")
        listOf("cooked = 1", "deleted = 0", "plannedDate <= :today").forEach { assertTrue(it, it in sql) }
    }

    @Test fun `repository merges both sources for the given day`() = runTest {
        val weekplanDao = mockk<WeekplanDao> {
            every { observePastPlannedDates("2026-12-11") } returns flowOf(listOf(RecipeDate("r1", "2026-12-01")))
        }
        val historyDao = mockk<RecipeHistoryDao> {
            every { observeConfirmedCookDates("2026-12-11") } returns flowOf(listOf(RecipeDate("r1", "2026-12-08")))
        }
        val stat = CookedStatsRepository(weekplanDao, historyDao).observe("r1", today).first()
        assertEquals(CookedStat(LocalDate.of(2026, 12, 8), count = 2), stat)
    }
}
