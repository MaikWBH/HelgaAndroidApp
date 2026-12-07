package com.helga.android

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.model.WeekplanUndo
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.repository.WeekplanRepository
import com.helga.android.data.sync.SyncScheduler
import com.helga.android.ui.weekplan.WeekplanEvent
import com.helga.android.ui.weekplan.WeekplanViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * Welche Tage die Woche zeigt und wie Anhängen, Abhängen und Verschieben ans Repository gehen
 * (wochenplan A18/A19). Die Rechenregeln selbst stehen in [WeekplanWeekTest].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WeekplanViewModelWeekTest {

    private val monday = LocalDate.now().with(DayOfWeek.MONDAY)
    private val own = (0..6).map { WeekplanDayEntity(id = "o$it", planDate = monday.plusDays(it.toLong()).toString()) }
    private val nextMonday = WeekplanDayEntity(id = "n0", planDate = monday.plusDays(7).toString())
    private val stored = MutableStateFlow(own + nextMonday)
    private val repository = mockk<WeekplanRepository>(relaxed = true) {
        every { observeDaysBetween(any(), any()) } returns stored
    }
    private val preferences = mockk<AppPreferences>(relaxed = true) {
        every { weekplanDays } returns flowOf(7)
    }
    private val syncScheduler = mockk<SyncScheduler>(relaxed = true)
    private lateinit var viewModel: WeekplanViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val weekplanDao = mockk<WeekplanDao>(relaxed = true) {
            every { observeRecipesForDays(any()) } returns flowOf(emptyList())
        }
        val recipeDao = mockk<RecipeDao>(relaxed = true) {
            every { observeAll() } returns flowOf(emptyList())
        }
        viewModel = WeekplanViewModel(
            repository = repository,
            recipeDao = recipeDao,
            recipeHistoryDao = mockk(relaxed = true),
            shoppingDao = mockk(relaxed = true),
            weekplanDao = weekplanDao,
            weekplanSettingsDao = mockk(relaxed = true),
            weekplanConstraintsDao = mockk(relaxed = true),
            preferences = preferences,
            syncScheduler = syncScheduler,
            apiFactory = mockk(relaxed = true),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Überspringt den Startwert: ob er vor der ersten Wochenliste ankommt, hängt von der Reihenfolge ab. */
    private suspend fun <T> ReceiveTurbine<T>.awaitMatching(predicate: (T) -> Boolean): T {
        while (true) {
            val item = awaitItem()
            if (predicate(item)) return item
        }
    }

    @Test
    fun `week hides the following week's days but shows days appended to it`() = runTest {
        val appended = nextMonday.copy(appendedToWeek = monday.toString())
        viewModel.days.test {
            assertEquals(own, awaitMatching { it.isNotEmpty() })
            stored.value = own + appended
            assertEquals(own + appended, awaitItem())
        }
    }

    @Test
    fun `appending a day past the planning period links it to this week`() = runTest {
        coEvery { repository.getOrCreateDay(nextMonday.planDate) } returns nextMonday
        viewModel.days.test {
            awaitMatching { it.size == own.size }
            viewModel.addDayToWeek()
            cancelAndIgnoreRemainingEvents()
        }
        coVerify { repository.setAppendedToWeek("n0", monday.toString()) }
    }

    @Test
    fun `moving a recipe targets the same weekday next week and offers undo`() = runTest {
        val entry = WeekplanRecipeEntity(id = "e1", weekplanDayId = "o1", recipeId = "r1")
        val undo = WeekplanUndo(restore = listOf(entry))
        coEvery { repository.moveRecipe(entry, "2026-12-15") } returns undo

        viewModel.events.test {
            viewModel.moveToNextWeek(entry, "2026-12-08")
            assertEquals(WeekplanEvent.Moved("2026-12-15", undo), awaitItem())
        }
        coVerify { syncScheduler.triggerOneShot() }
    }

    @Test
    fun `days open and close independently and a week change closes all`() = runTest {
        viewModel.expandedDayIds.test {
            assertEquals(emptySet<String>(), awaitItem())
            viewModel.toggleDay("o1")
            assertEquals(setOf("o1"), awaitItem())
            viewModel.toggleDay("o3")
            assertEquals(setOf("o1", "o3"), awaitItem())
            viewModel.toggleDay("o1")
            assertEquals(setOf("o3"), awaitItem())
            viewModel.nextWeek()
            assertEquals(emptySet<String>(), awaitItem())
        }
    }

    @Test
    fun `detaching or deleting an open day closes it`() = runTest {
        viewModel.toggleDay("o5")
        viewModel.toggleDay("o6")
        viewModel.detachDay(own[5])
        viewModel.deleteDay("o6")
        assertEquals(emptySet<String>(), viewModel.expandedDayIds.value)
    }

    @Test
    fun `saving an unchanged note does not touch the day`() = runTest {
        viewModel.days.test {
            awaitMatching { it.size == own.size }
            viewModel.updateNote("o1", own[1].note)
            viewModel.updateNote("o2", "Essen bei Oma")
            cancelAndIgnoreRemainingEvents()
        }
        coVerify(exactly = 0) { repository.updateNote("o1", any()) }
        coVerify { repository.updateNote("o2", "Essen bei Oma") }
    }
}
