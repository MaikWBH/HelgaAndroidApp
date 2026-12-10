package com.helga.android

import app.cash.turbine.test
import com.helga.android.ui.widget.dayTicks
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/** Heute-Widget (plattform A8): springt kurz nach Mitternacht auf den neuen Tag. */
class DayTicksTest {

    @Test
    fun `day ticks emit today and again after midnight`() = runTest {
        val start = LocalDateTime.of(2026, 12, 9, 23, 59)
        val now = { start.plus(Duration.ofMillis(testScheduler.currentTime)) }

        dayTicks(now).test {
            assertEquals(LocalDate.of(2026, 12, 9), awaitItem())
            // advanceTimeBy führt Aufgaben genau am Zielzeitpunkt nicht aus, daher 1 ms mehr.
            advanceTimeBy(61_001)
            assertEquals(LocalDate.of(2026, 12, 10), awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
    }
}
