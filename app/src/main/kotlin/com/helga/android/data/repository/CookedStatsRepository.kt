package com.helga.android.data.repository

import com.helga.android.data.local.dao.RecipeHistoryDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.model.CookedStat
import com.helga.android.data.model.cookedStats
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** „Zuletzt gekocht“ (rezepte A13): aus vergangenen Plantagen und bestätigtem Kochen in der Kochansicht. */
@Singleton
class CookedStatsRepository @Inject constructor(
    private val weekplanDao: WeekplanDao,
    private val recipeHistoryDao: RecipeHistoryDao,
) {
    fun observeAll(today: LocalDate = LocalDate.now()): Flow<Map<String, CookedStat>> =
        combine(
            weekplanDao.observePastPlannedDates(today.toString()),
            recipeHistoryDao.observeConfirmedCookDates(today.toString()),
        ) { planned, confirmed -> cookedStats(planned, confirmed) }

    fun observe(recipeId: String, today: LocalDate = LocalDate.now()): Flow<CookedStat?> =
        observeAll(today).map { it[recipeId] }.distinctUntilChanged()
}
