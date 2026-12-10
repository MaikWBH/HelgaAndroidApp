package com.helga.android.ui.widget

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Das heutige Datum, dann erneut 1 s nach jeder Mitternacht — endlos. Das Heute-Widget wechselt
 * so bei laufendem Prozess pünktlich auf den neuen Tag (sonst erst mit `updatePeriodMillis`).
 */
fun dayTicks(now: () -> LocalDateTime = LocalDateTime::now): Flow<LocalDate> = flow {
    while (true) {
        val today = now().toLocalDate()
        emit(today)
        val nextTick = today.plusDays(1).atStartOfDay().plusSeconds(1)
        delay(Duration.between(now(), nextTick).toMillis().coerceAtLeast(0L))
    }
}
