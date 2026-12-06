package com.helga.android.ui.weekplan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.RecipeFeedbackEntity
import com.helga.android.data.local.entity.RecipeHistoryEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.local.entity.WeekplanConstraintsEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanDayMarkerEntity
import com.helga.android.data.local.entity.WeekplanExtraEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import com.helga.android.data.model.NewWeekplanEntry
import com.helga.android.data.model.PlanChange
import com.helga.android.data.model.WeekplanExportItem
import com.helga.android.data.model.WeekplanNutrition
import com.helga.android.data.model.WeekplanUndo
import com.helga.android.data.local.dao.RecipeDao
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.data.local.dao.RecipeFeedbackDao
import com.helga.android.data.local.dao.RecipeHistoryDao
import com.helga.android.data.local.dao.ShoppingDao
import com.helga.android.data.local.dao.WeekplanConstraintsDao
import com.helga.android.data.local.dao.WeekplanDao
import com.helga.android.data.local.dao.WeekplanSettingsDao
import com.helga.android.data.remote.dto.WeekplanAssignmentDto
import com.helga.android.data.repository.WeekplanRepository
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
data class DaySummary(val recipeCount: Int, val extraCount: Int)

/**
 * Export-Vorschau: alle Kandidaten (Rezeptzutaten + Extras) für die gewählten Tage, bevor sie in
 * die Einkaufsliste geschrieben werden. `deselected` hält die per Checkbox abgewählten Items.
 */
data class ExportPreviewState(
    val items: List<WeekplanExportItem>,
    val listId: String,
    val deselected: Set<String> = emptySet(),
)

/** Einmalige Rückmeldungen an die Wochenansicht (Hinweisleiste, wochenplan A17). */
sealed interface WeekplanEvent {
    /** Für „Rückgängig" in der Hinweisleiste; `null` = nichts zurückzunehmen. */
    val undo: WeekplanUndo? get() = null

    /** Plan erstellt oder Vorwoche übernommen: [count] Rezepte neu eingeplant. */
    data class Planned(val count: Int, val warning: String?, override val undo: WeekplanUndo) : WeekplanEvent
    data class Swapped(val recipeName: String, override val undo: WeekplanUndo) : WeekplanEvent
    data object NothingToPlan : WeekplanEvent
    data object NoRecipes : WeekplanEvent
    data object NoAlternative : WeekplanEvent
    data object NoPreviousWeek : WeekplanEvent
}

sealed interface WeekplanGenerateStatus {
    data object Idle : WeekplanGenerateStatus
    data object Loading : WeekplanGenerateStatus
    data class Proposal(
        val assignments: List<WeekplanAssignmentDto>,
        val warnings: List<String> = emptyList(),
    ) : WeekplanGenerateStatus
    data class Error(val message: String) : WeekplanGenerateStatus
}

@HiltViewModel
class WeekplanViewModel @Inject constructor(
    private val repository: WeekplanRepository,
    private val recipeDao: RecipeDao,
    private val recipeRepository: RecipeRepository,
    private val recipeHistoryDao: RecipeHistoryDao,
    private val recipeFeedbackDao: RecipeFeedbackDao,
    private val shoppingDao: ShoppingDao,
    private val weekplanDao: WeekplanDao,
    private val weekplanSettingsDao: WeekplanSettingsDao,
    private val weekplanConstraintsDao: WeekplanConstraintsDao,
    private val preferences: AppPreferences,
    private val syncScheduler: SyncScheduler,
    private val apiFactory: com.helga.android.data.remote.SyncApiFactory,
) : ViewModel() {

    private val _selectedDayId = MutableStateFlow<String?>(null)
    private val _weekOffset = MutableStateFlow(0)
    val weekOffset: StateFlow<Int> = _weekOffset.asStateFlow()

    private fun mondayForOffset(offset: Int): LocalDate =
        LocalDate.now().with(DayOfWeek.MONDAY).plusWeeks(offset.toLong())

    val weekLabel: StateFlow<String> = _weekOffset.map { offset ->
        val monday = mondayForOffset(offset)
        val sunday = monday.plusDays(6)
        val kw = monday.get(WeekFields.of(Locale.getDefault()).weekOfWeekBasedYear())
        val fmt = DateTimeFormatter.ofPattern("dd.MM.")
        "KW $kw · ${monday.format(fmt)}–${sunday.format(fmt)}"
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val days: StateFlow<List<WeekplanDayEntity>> = _weekOffset.flatMapLatest { offset ->
        val monday = mondayForOffset(offset)
        val fmt = DateTimeFormatter.ISO_LOCAL_DATE
        // Fenster bis zum Maximum der Zeitraum-Einstellung (7/10/14 Tage) statt fest auf
        // Mo-So begrenzt – sonst blieben Tage 8-14 bei einer 10/14-Tage-Einstellung
        // unsichtbar, und eine einmalige Verlängerung (addDayToWeek) hätte nichts anzuzeigen.
        repository.observeDaysBetween(
            startDate = monday.format(fmt),
            endDate = monday.plusDays(13).format(fmt),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Ob für die aktuell angezeigte Woche noch ein weiterer Tag angehängt werden kann (Deckel 14). */
    val canExtendWeek: StateFlow<Boolean> = days.map { it.size < 14 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val weekplanRecipes: StateFlow<List<WeekplanRecipeEntity>> = _selectedDayId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else repository.observeRecipesForDay(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val weekplanExtras: StateFlow<List<WeekplanExtraEntity>> = _selectedDayId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else repository.observeExtrasForDay(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val daySummaries: StateFlow<Map<String, DaySummary>> = days
        .flatMapLatest { dayList ->
            if (dayList.isEmpty()) flowOf(emptyMap())
            else {
                val countFlows = dayList.map { day ->
                    combine(
                        weekplanDao.observeRecipeCount(day.id),
                        weekplanDao.observeExtraCount(day.id),
                    ) { rc, ec -> day.id to DaySummary(rc, ec) }
                }
                combine(countFlows) { pairs -> pairs.toMap() }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // Rezepte aller Tage der Woche – damit jeder Tag direkt seine Rezepte zeigt
    val weekRecipes: StateFlow<Map<String, List<WeekplanRecipeEntity>>> = days
        .flatMapLatest { dayList ->
            if (dayList.isEmpty()) flowOf(emptyMap())
            else weekplanDao.observeRecipesForDays(dayList.map { it.id })
                .map { recipes -> recipes.groupBy { it.weekplanDayId } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // Extras aller Tage der Woche – direkt sichtbar ohne Tag anzuklicken
    val weekExtras: StateFlow<Map<String, List<WeekplanExtraEntity>>> = days
        .flatMapLatest { dayList ->
            if (dayList.isEmpty()) flowOf(emptyMap())
            else weekplanDao.observeExtrasForDays(dayList.map { it.id })
                .map { extras -> extras.groupBy { it.weekplanDayId } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    // Marker-Bibliothek (wochenplan A11) – nutzerdefinierte, wiederverwendbare Tagesmarker.
    val allMarkers: StateFlow<List<WeekplanDayMarkerEntity>> = repository.observeMarkers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // Marker je Tag der Woche, aufgelöst auf die volle Entity (Name+Farbe) über die Bibliothek.
    val weekMarkers: StateFlow<Map<String, List<WeekplanDayMarkerEntity>>> = combine(
        days.flatMapLatest { dayList ->
            if (dayList.isEmpty()) flowOf(emptyList())
            else repository.observeMarkerAssignmentsForDays(dayList.map { it.id })
        },
        allMarkers,
    ) { assignments, markers ->
        val markerById = markers.associateBy { it.id }
        assignments
            .mapNotNull { assignment -> markerById[assignment.markerId]?.let { assignment.weekplanDayId to it } }
            .groupBy({ it.first }, { it.second })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val allRecipes: StateFlow<Map<String, RecipeEntity>> = recipeDao.observeAll()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val weekBalance: StateFlow<WeekBalance> = combine(days, allRecipes) { dayList, recipesMap ->
        val recipesByDay = dayList.associate { it.id to weekplanDao.recipesForDay(it.id) }
        computeWeekBalance(recipesByDay, recipesMap)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeekBalance())

    val weekNutrition: StateFlow<WeekplanNutrition?> = combine(days, weekRecipes) { dayList, _ ->
        if (dayList.isEmpty()) null
        else repository.getWeekplanNutrition(dayList.first().planDate, dayList.last().planDate)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _events = MutableSharedFlow<WeekplanEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<WeekplanEvent> = _events.asSharedFlow()

    /** Schon gezeigte Alternativen je Eintrag, damit wiederholtes Tauschen nicht zurückspringt. */
    private val swapHistory = SwapHistory()

    private val _exportEvent = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val exportEvent = _exportEvent

    val serverUrl: StateFlow<String> = preferences.connection
        .map { it.serverUrl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val userAllergies: StateFlow<List<String>> = preferences.allergies
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val shoppingLists: StateFlow<List<ShoppingListEntity>> = shoppingDao.observeLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val defaultShoppingListId: StateFlow<String> = preferences.defaultShoppingListId
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _exportPreview = MutableStateFlow<ExportPreviewState?>(null)
    val exportPreview: StateFlow<ExportPreviewState?> = _exportPreview.asStateFlow()

    val selectedDayId: StateFlow<String?> = _selectedDayId

    val constraints: StateFlow<WeekplanConstraintsEntity> = weekplanConstraintsDao.observe()
        .map { it ?: WeekplanConstraintsEntity() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeekplanConstraintsEntity())

    /** Zahlen für das Erstellen-Sheet: freie Tage, neu zu belegende Tage, feste Rezepte. */
    val planPreview: StateFlow<PlanPreview> = combine(days, weekRecipes, preferences.weekplanDays) { dayList, recipesByDay, planDays ->
        planPreview(dayList.take(planDays), recipesByDay)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlanPreview())

    private val _generateStatus = MutableStateFlow<WeekplanGenerateStatus>(WeekplanGenerateStatus.Idle)
    val generateStatus: StateFlow<WeekplanGenerateStatus> = _generateStatus

    val feedbackForSelectedDay: StateFlow<Map<String, Int>> = _selectedDayId
        .flatMapLatest { dayId ->
            val planDate = days.value.find { it.id == dayId }?.planDate
            if (planDate == null) flowOf(emptyMap())
            else recipeFeedbackDao.observeForDate(planDate)
                .map { list -> list.associate { it.recipeId to it.liked } }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun selectDay(id: String) {
        _selectedDayId.value = id
    }

    fun nextWeek() {
        _weekOffset.value++
        _selectedDayId.value = null
    }

    fun prevWeek() {
        _weekOffset.value--
        _selectedDayId.value = null
    }

    fun goToCurrentWeek() {
        _weekOffset.value = 0
        _selectedDayId.value = null
    }

    fun ensureWeek() {
        viewModelScope.launch {
            val dayCount = preferences.weekplanDays.first()
            val monday = mondayForOffset(_weekOffset.value)
            val fmt = DateTimeFormatter.ISO_LOCAL_DATE
            (0 until dayCount).forEach { offset ->
                repository.getOrCreateDay(monday.plusDays(offset.toLong()).format(fmt))
            }
            syncScheduler.triggerOneShot()
        }
    }

    fun saveWeekplanSettings(planDays: Int, shoppingDay: Int) {
        viewModelScope.launch {
            val validDays = if (planDays in setOf(7, 10, 14)) planDays else 7
            val validShoppingDay = shoppingDay.coerceIn(0, 6)
            val now = System.currentTimeMillis()
            preferences.saveWeekplanDays(validDays)
            preferences.saveShoppingDay(validShoppingDay)
            weekplanSettingsDao.upsert(
                com.helga.android.data.local.entity.WeekplanSettingsEntity(
                    id = "global",
                    planDays = validDays,
                    shoppingDay = validShoppingDay,
                    updatedAt = now,
                    dirty = 1,
                )
            )
            syncScheduler.triggerOneShot()
        }
    }

    fun updateNote(dayId: String, note: String) {
        viewModelScope.launch {
            repository.updateNote(dayId, note)
            syncScheduler.triggerOneShot()
        }
    }

    fun toggleQuickDay(day: WeekplanDayEntity) {
        viewModelScope.launch {
            val updated = day.copy(
                isQuickDay = if (day.isQuickDay == 0) 1 else 0,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            )
            weekplanDao.upsertDay(updated)
            syncScheduler.triggerOneShot()
        }
    }

    fun toggleGuestDay(day: WeekplanDayEntity) {
        viewModelScope.launch {
            val updated = day.copy(
                isGuestDay = if (day.isGuestDay == 0) 1 else 0,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            )
            weekplanDao.upsertDay(updated)
            syncScheduler.triggerOneShot()
        }
    }

    /**
     * Markiert einen Tag als "kein Kochen nötig" oder hebt das wieder auf. Beim Aktivieren
     * werden bereits zugewiesene Rezepte/Extras entfernt (siehe [WeekplanRepository.setSkipped])
     * – der Aufrufer muss vorher warnen, falls der Tag noch belegt war.
     */
    fun toggleSkipped(day: WeekplanDayEntity) {
        viewModelScope.launch {
            repository.setSkipped(day.id, day.isSkipped == 0)
            syncScheduler.triggerOneShot()
        }
    }

    /**
     * Sperrt einen Tag gegen Überschreiben durch Wochenplan-Generierung und Reroll, oder hebt
     * die Sperre wieder auf (wochenplan A10 — Ankerrezepte). Ersetzt den bisherigen impliziten
     * Mechanismus ("jeder Tag mit Rezept bleibt automatisch stehen"): ohne Sperre wird ein Tag
     * bei „Woche generieren" jetzt auch dann neu belegt, wenn er bereits ein Rezept hat.
     */
    fun toggleLocked(day: WeekplanDayEntity) {
        viewModelScope.launch {
            weekplanDao.setLocked(day.id, if (day.isLocked == 0) 1 else 0, System.currentTimeMillis())
            syncScheduler.triggerOneShot()
        }
    }

    /** Wiederverwendbare Tagesmarker-Bibliothek pflegen (wochenplan A11). */
    fun createMarker(name: String, color: String) {
        viewModelScope.launch {
            repository.createMarker(name, color)
            syncScheduler.triggerOneShot()
        }
    }

    fun updateMarker(marker: WeekplanDayMarkerEntity, name: String, color: String) {
        viewModelScope.launch {
            repository.updateMarker(marker, name, color)
            syncScheduler.triggerOneShot()
        }
    }

    fun deleteMarker(marker: WeekplanDayMarkerEntity) {
        viewModelScope.launch {
            repository.deleteMarker(marker)
            syncScheduler.triggerOneShot()
        }
    }

    /** Ordnet einen Marker dem gewählten Tag zu oder entfernt ihn wieder. */
    fun toggleMarkerOnDay(dayId: String, markerId: String) {
        viewModelScope.launch {
            repository.toggleMarkerOnDay(dayId, markerId)
            syncScheduler.triggerOneShot()
        }
    }

    /**
     * Verlängert die aktuell angezeigte Woche einmalig um einen Tag (bis zu 14 Tage ab
     * Montag), ohne die globale Zeitraum-Einstellung zu ändern.
     */
    fun addDayToWeek() {
        viewModelScope.launch {
            val monday = mondayForOffset(_weekOffset.value)
            val fmt = DateTimeFormatter.ISO_LOCAL_DATE
            val maxDate = monday.plusDays(13)
            val lastDate = days.value.maxOfOrNull { LocalDate.parse(it.planDate, fmt) }
                ?: monday.minusDays(1)
            if (lastDate >= maxDate) return@launch
            repository.getOrCreateDay(lastDate.plusDays(1).format(fmt))
            syncScheduler.triggerOneShot()
        }
    }

    fun setFeedback(recipeId: String, planDate: String, liked: Int) {
        viewModelScope.launch {
            val existing = recipeFeedbackDao.findByRecipeAndDate(recipeId, planDate)
            val newLiked = if (existing?.liked == liked) 0 else liked
            val entity = existing?.copy(
                liked = newLiked,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            ) ?: RecipeFeedbackEntity(
                id = java.util.UUID.randomUUID().toString(),
                recipeId = recipeId,
                plannedDate = planDate,
                liked = newLiked,
                updatedAt = System.currentTimeMillis(),
                dirty = 1,
            )
            recipeFeedbackDao.upsert(entity)
            recipeRepository.recalculateRating(recipeId)
            syncScheduler.triggerOneShot()
        }
    }

    fun addRecipe(dayId: String, recipeId: String) {
        viewModelScope.launch {
            repository.addRecipe(dayId, recipeId)
            val planDate = days.value.find { it.id == dayId }?.planDate
            if (planDate != null) recordHistory(recipeId, planDate)
            syncScheduler.triggerOneShot()
        }
    }

    fun removeRecipe(entry: WeekplanRecipeEntity) {
        viewModelScope.launch {
            repository.removeRecipe(entry)
            syncScheduler.triggerOneShot()
        }
    }

    fun setMealSlot(entry: WeekplanRecipeEntity, mealSlot: String) {
        viewModelScope.launch {
            repository.setMealSlot(entry, mealSlot)
            syncScheduler.triggerOneShot()
        }
    }

    fun addExtra(dayId: String, text: String) {
        viewModelScope.launch {
            repository.addExtra(dayId, text)
            syncScheduler.triggerOneShot()
        }
    }

    fun removeExtra(extra: WeekplanExtraEntity) {
        viewModelScope.launch {
            repository.removeExtra(extra)
            syncScheduler.triggerOneShot()
        }
    }

    fun deleteDay(dayId: String) {
        viewModelScope.launch {
            repository.deleteDay(dayId)
            if (_selectedDayId.value == dayId) _selectedDayId.value = null
            syncScheduler.triggerOneShot()
        }
    }

    /** Startet die Export-Vorschau für einen Tag oder die ganze Woche — schreibt noch nichts. */
    fun startExportPreview(dayId: String, shoppingListId: String, servings: Int = 0) {
        viewModelScope.launch {
            val dayIds = if (dayId == "all") days.value.map { it.id } else listOf(dayId)
            val items = repository.collectExportItems(dayIds, servings)
            _exportPreview.value = ExportPreviewState(items = items, listId = shoppingListId)
        }
    }

    /** Wechselt die Abwahl eines einzelnen Produkts in der Export-Vorschau. */
    fun toggleExportItem(key: String) {
        _exportPreview.update { state ->
            state?.copy(
                deselected = if (key in state.deselected) state.deselected - key else state.deselected + key,
            )
        }
    }

    /** Schreibt die in der Vorschau noch ausgewählten Produkte in die Einkaufsliste. */
    fun confirmExportPreview() {
        val state = _exportPreview.value ?: return
        viewModelScope.launch {
            val selected = state.items.filter { it.key !in state.deselected }
            repository.applyExportItems(selected, state.listId)
            syncScheduler.triggerOneShot()
            _exportPreview.value = null
        }
    }

    fun cancelExportPreview() {
        _exportPreview.value = null
    }

    fun saveConstraints(
        maxMeat: Int,
        maxFish: Int,
        minVeg: Int,
        maxRepeat: Int,
        maxKcalPerPortion: Int = 700,
        preferOrganic: Boolean = false,
        excludeAllergens: List<String> = emptyList(),
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val allergenJson = com.squareup.moshi.Moshi.Builder().build()
                .adapter(List::class.java).toJson(excludeAllergens)
            weekplanConstraintsDao.upsert(
                WeekplanConstraintsEntity(
                    id = "global",
                    maxMeatPerWeek = maxMeat,
                    maxFishPerWeek = maxFish,
                    minVegetarianPerWeek = minVeg,
                    maxRepeatDays = maxRepeat,
                    maxKcalPerPortion = maxKcalPerPortion,
                    preferOrganic = if (preferOrganic) 1 else 0,
                    excludeAllergens = allergenJson,
                    updatedAt = now,
                    dirty = 1,
                )
            )
            syncScheduler.triggerOneShot()
        }
    }

    /**
     * Gemeinsame Kandidaten-Filter für Generierung und Neuwürfeln — holt die für den
     * Allergen-Filter nötigen Zutaten (nur wenn tatsächlich Allergene ausgeschlossen sind) und
     * delegiert die eigentliche Filterlogik an die reine, testbare [filterCandidateRecipes].
     */
    private suspend fun applyRecipeFilters(
        candidates: List<RecipeEntity>,
        constraints: WeekplanConstraintsEntity,
        warnings: MutableList<String>? = null,
    ): List<RecipeEntity> {
        val excludeAllergens = parseAllergenJson(constraints.excludeAllergens)
        val ingredientsByRecipe = if (excludeAllergens.isEmpty()) {
            emptyMap()
        } else {
            recipeDao.allActiveIngredients().groupBy({ it.recipeId }, { it.food })
        }
        return filterCandidateRecipes(candidates, constraints, ingredientsByRecipe, warnings)
    }

    /** Der eingestellte Planungszeitraum (7/10/14 Tage) ab Montag der angezeigten Woche. */
    private suspend fun planningWindow(): List<WeekplanDayEntity> =
        days.value.take(preferences.weekplanDays.first())

    /** Aktive Rezepte ohne kürzlich gekochte (Wiederholungssperre), durch die gemeinsamen Filter. */
    private suspend fun candidatePool(
        c: WeekplanConstraintsEntity,
        warnings: MutableList<String>? = null,
    ): List<RecipeEntity> {
        val active = allRecipes.value.values.filter { it.deleted == 0 }
        val since = LocalDate.now().minusDays(c.maxRepeatDays.toLong())
            .format(DateTimeFormatter.ISO_LOCAL_DATE)
        val recent = recipeHistoryDao.getRecentRecipeIds(since).toSet()
        val fresh = active.filter { it.id !in recent }.ifEmpty { active }
        return applyRecipeFilters(fresh, c, warnings)
    }

    private suspend fun planScoring(c: WeekplanConstraintsEntity): PlanScoring = PlanScoring(
        feedbackScores = recipeFeedbackDao.getAll()
            .groupBy { it.recipeId }
            .mapValues { (_, entries) -> entries.sumOf { it.liked } },
        organicIds = if (c.preferOrganic == 1) recipeDao.recipeIdsWithOrganicTag().toSet() else emptySet(),
    )

    private suspend fun storeConstraints(updated: WeekplanConstraintsEntity) {
        weekplanConstraintsDao.upsert(
            updated.copy(id = "global", updatedAt = System.currentTimeMillis(), dirty = 1)
        )
    }

    /**
     * Plan erstellen (wochenplan A17). [rules] kommen aus dem Erstellen-Sheet und werden
     * gespeichert, falls sie geändert wurden. Das Ergebnis landet direkt in der Woche; die
     * Hinweisleiste bietet „Rückgängig".
     */
    fun createPlan(mode: PlanMode, rules: WeekplanConstraintsEntity) {
        viewModelScope.launch {
            val rulesChanged = rules != constraints.value
            if (rulesChanged) storeConstraints(rules)
            val window = planningWindow()
            val recipesByDay = repository.recipesForDays(window.map { it.id }).groupBy { it.weekplanDayId }
            val targets = planTargets(window, recipesByDay, mode)
            if (targets.daysToFill.isEmpty()) {
                if (rulesChanged) syncScheduler.triggerOneShot()
                _events.emit(WeekplanEvent.NothingToPlan)
                return@launch
            }
            val warnings = mutableListOf<String>()
            val pool = candidatePool(rules, warnings)
            if (pool.isEmpty()) {
                if (rulesChanged) syncScheduler.triggerOneShot()
                _events.emit(WeekplanEvent.NoRecipes)
                return@launch
            }
            val recipesMap = allRecipes.value
            val additions = planWeek(
                daysToFill = targets.daysToFill,
                pool = pool,
                kept = targets.kept.mapNotNull { recipesMap[it.recipeId] },
                rules = rules.toPlanRules(),
                scoring = planScoring(rules),
            )
            val undo = repository.applyPlanChange(PlanChange(removals = targets.removals, additions = additions))
            recordHistory(additions, window)
            syncScheduler.triggerOneShot()
            _events.emit(WeekplanEvent.Planned(additions.size, warnings.firstOrNull(), undo))
        }
    }

    /**
     * Tausch-Knopf (wochenplan A17): ersetzt nur dieses Rezept, gleiche Art bevorzugt. Wiederholtes
     * Tippen bringt jeweils ein neues Rezept; sind alle durch, beginnt die Runde von vorn.
     */
    fun swapRecipe(entry: WeekplanRecipeEntity) {
        if (entry.isLocked == 1) return
        viewModelScope.launch {
            val day = days.value.find { it.id == entry.weekplanDayId } ?: return@launch
            val c = constraints.value
            val recipesMap = allRecipes.value
            val weekOthers = repository.recipesForDays(planningWindow().map { it.id })
                .filter { it.id != entry.id }
                .mapNotNull { recipesMap[it.recipeId] }
            val pool = candidatePool(c)
            val scoring = planScoring(c)
            fun pick() = pickAlternative(
                day = day,
                current = recipesMap[entry.recipeId],
                pool = pool,
                weekOthers = weekOthers,
                excludeIds = swapHistory.excluded(entry.id, entry.recipeId),
                rules = c.toPlanRules(),
                scoring = scoring,
            )
            val chosen = pick() ?: run {
                swapHistory.restart(entry.id, entry.recipeId)
                pick()
            }
            if (chosen == null) {
                _events.emit(WeekplanEvent.NoAlternative)
                return@launch
            }
            val undo = repository.replaceRecipe(entry, chosen.id)
            recordHistory(chosen.id, day.planDate)
            syncScheduler.triggerOneShot()
            _events.emit(WeekplanEvent.Swapped(chosen.name.ifBlank { chosen.slug }, undo))
        }
    }

    /** Schloss pro Rezept (wochenplan A17). */
    fun toggleRecipeLock(entry: WeekplanRecipeEntity) {
        viewModelScope.launch {
            repository.setRecipeLocked(entry, locked = entry.isLocked == 0)
            syncScheduler.triggerOneShot()
        }
    }

    /** „Rückgängig" aus der Hinweisleiste. */
    fun undo(undo: WeekplanUndo) {
        viewModelScope.launch {
            repository.undo(undo)
            syncScheduler.triggerOneShot()
        }
    }

    fun generateWeekplan() {
        _generateStatus.value = WeekplanGenerateStatus.Loading
        viewModelScope.launch {
            try {
                val c = constraints.value
                val dayCount = preferences.weekplanDays.first()
                val currentDays = days.value.take(dayCount).filter { it.isSkipped == 0 }
                if (currentDays.isEmpty()) {
                    _generateStatus.value = WeekplanGenerateStatus.Error("Keine Tage vorhanden")
                    return@launch
                }

                // --- Anker-Rezepte: gesperrte Tage mit vorhandenem Rezept bleiben unangetastet,
                // alle anderen (auch bereits befüllte) werden neu generiert (wochenplan A10) ---
                val anchorDays = mutableMapOf<String, List<WeekplanRecipeEntity>>()
                currentDays.filter { it.isLocked == 1 }.forEach { day ->
                    val existing = weekplanDao.recipesForDay(day.id)
                    if (existing.isNotEmpty()) anchorDays[day.id] = existing
                }

                // Kürzlich geplante Rezepte ausschließen (Wiederholungssperre)
                val since = LocalDate.now().minusDays(c.maxRepeatDays.toLong())
                    .format(DateTimeFormatter.ISO_LOCAL_DATE)
                val recentIds = recipeHistoryDao.getRecentRecipeIds(since).toSet()

                // Feedback-Scores laden (positiv = bevorzugt, negativ = vermeiden)
                val allFeedback = recipeFeedbackDao.getAll()
                val feedbackScores = allFeedback
                    .groupBy { it.recipeId }
                    .mapValues { (_, entries) -> entries.sumOf { it.liked } }

                // Alle verfügbaren Rezepte
                val allRecipesList = allRecipes.value.values.toList()
                    .filter { it.deleted == 0 }
                val candidates = allRecipesList.filter { it.id !in recentIds }
                    .ifEmpty { allRecipesList } // Fallback wenn alle kürzlich geplant

                if (candidates.isEmpty()) {
                    _generateStatus.value = WeekplanGenerateStatus.Error("Keine Rezepte verfügbar")
                    return@launch
                }

                val warnings = mutableListOf<String>()
                val seasonAware = applyRecipeFilters(candidates, c, warnings)

                // Rezepte nach Typ kategorisieren
                val meatRecipes = seasonAware.filter { it.proteinType.lowercase() in listOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein") }
                val fishRecipes = seasonAware.filter { it.proteinType.lowercase() in listOf("fisch", "fish", "meeresfrüchte", "seafood") }
                val vegRecipes = seasonAware.filter { it.proteinType.lowercase() in listOf("vegetarisch", "vegetarian", "vegan") }
                val otherRecipes = seasonAware.filter { it !in meatRecipes && it !in fishRecipes && it !in vegRecipes }

                val quickRecipes = seasonAware.filter { it.effort.lowercase() in listOf("einfach", "easy", "schnell", "quick", "15min", "20min", "30min") }
                val fancyRecipes = seasonAware.filter { it.effort.lowercase() in listOf("aufwendig", "elaborate", "gourmet", "fancy") }

                val organicIds = if (c.preferOrganic == 1) recipeDao.recipeIdsWithOrganicTag().toSet() else emptySet()

                val assignments = mutableListOf<WeekplanAssignmentDto>()
                val usedIds = mutableSetOf<String>()
                val usedCuisines = mutableListOf<String>()
                var meatCount = 0
                var fishCount = 0
                var vegCount = 0

                // Anker-Rezepte in Bilanz einrechnen
                anchorDays.values.flatten().forEach { wr ->
                    val recipe = allRecipes.value[wr.recipeId]
                    usedIds.add(wr.recipeId)
                    if (recipe != null) {
                        when {
                            recipe in meatRecipes || recipe.proteinType.lowercase() in listOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein") -> meatCount++
                            recipe in fishRecipes || recipe.proteinType.lowercase() in listOf("fisch", "fish", "meeresfrüchte", "seafood") -> fishCount++
                            recipe in vegRecipes || recipe.proteinType.lowercase() in listOf("vegetarisch", "vegetarian", "vegan") -> vegCount++
                        }
                        if (recipe.cuisine.isNotBlank()) usedCuisines.add(recipe.cuisine.lowercase())
                    }
                }

                for (day in currentDays) {
                    // Anker-Tag: bestehende Rezepte beibehalten
                    val anchorList = anchorDays[day.id]
                    if (anchorList != null) {
                        val anchorRecipe = anchorList.firstOrNull()
                        val recipe = anchorRecipe?.let { allRecipes.value[it.recipeId] }
                        assignments.add(
                            WeekplanAssignmentDto(
                                date = day.planDate,
                                recipeId = anchorRecipe?.recipeId ?: "",
                                recipeName = recipe?.name?.ifBlank { recipe.slug } ?: "Anker",
                                isLocked = true,
                            )
                        )
                        continue
                    }

                    val isQuick = day.isQuickDay == 1
                    val isGuest = day.isGuestDay == 1

                    // Pool für diesen Tag bestimmen
                    val dayPool = when {
                        // Pflicht-Vegetarisch wenn Quote noch nicht erreicht und wenig Tage übrig
                        vegCount < c.minVegetarianPerWeek && (currentDays.size - assignments.size) <= (c.minVegetarianPerWeek - vegCount) ->
                            (vegRecipes + otherRecipes).filter { it.id !in usedIds }

                        // Fleisch-Limit erreicht → kein Fleisch mehr
                        meatCount >= c.maxMeatPerWeek ->
                            (fishRecipes + vegRecipes + otherRecipes).filter { it.id !in usedIds }

                        // Fisch-Limit erreicht → kein Fisch mehr
                        fishCount >= c.maxFishPerWeek ->
                            (meatRecipes + vegRecipes + otherRecipes).filter { it.id !in usedIds }

                        else -> seasonAware.filter { it.id !in usedIds }
                    }

                    // Effort-Filter je nach Tages-Flag
                    val effortFiltered = when {
                        isQuick -> {
                            val quick = dayPool.filter { it in quickRecipes }
                            quick.ifEmpty { dayPool }
                        }
                        isGuest -> {
                            val fancy = dayPool.filter { it in fancyRecipes }
                            fancy.ifEmpty { dayPool }
                        }
                        else -> dayPool
                    }

                    val finalPool = effortFiltered.ifEmpty { dayPool }.ifEmpty { seasonAware }

                    // Küchen-Diversität: Rezepte bevorzugen deren Küche noch nicht 2× vorkommt
                    val diverseSorted = finalPool.sortedBy { recipe ->
                        val c2 = recipe.cuisine.lowercase()
                        if (c2.isBlank()) 0 else usedCuisines.count { it == c2 }
                    }

                    // Gewichtete Auswahl: Feedback-Score + Favoriten-Boost + Bio-Boost
                    val chosen = diverseSorted
                        .sortedByDescending {
                            (feedbackScores[it.id] ?: 0) +
                                (if (it.isFavorite == 1) 2 else 0) +
                                (if (it.id in organicIds) 1 else 0)
                        }
                        .let { sorted ->
                            // Top 40% bevorzugen, aber zufällig aus ihnen wählen
                            val topCount = maxOf(1, (sorted.size * 0.4).toInt())
                            sorted.take(topCount).random()
                        }

                    usedIds.add(chosen.id)
                    if (chosen.cuisine.isNotBlank()) usedCuisines.add(chosen.cuisine.lowercase())
                    when {
                        chosen in meatRecipes -> meatCount++
                        chosen in fishRecipes -> fishCount++
                        chosen in vegRecipes -> vegCount++
                    }

                    assignments.add(
                        WeekplanAssignmentDto(
                            date = day.planDate,
                            recipeId = chosen.id,
                            recipeName = chosen.name.ifBlank { chosen.slug },
                        )
                    )
                }

                _generateStatus.value = WeekplanGenerateStatus.Proposal(assignments, warnings)
            } catch (e: Exception) {
                _generateStatus.value = WeekplanGenerateStatus.Error(e.message ?: "Fehler bei der Generierung")
            }
        }
    }

    fun applyProposal(assignments: List<WeekplanAssignmentDto>) {
        viewModelScope.launch {
            assignments.forEach { assignment ->
                val day = days.value.find { it.planDate == assignment.date } ?: return@forEach
                val existing = repository.observeRecipesForDay(day.id).first()
                existing.forEach { entry ->
                    repository.removeRecipe(entry)
                }
                repository.addRecipe(day.id, assignment.recipeId)
                recordHistory(assignment.recipeId, assignment.date)
            }
            _generateStatus.value = WeekplanGenerateStatus.Idle
            syncScheduler.triggerOneShot()
            _exportEvent.tryEmit("applied")
        }
    }

    fun discardProposal() {
        _generateStatus.value = WeekplanGenerateStatus.Idle
    }

    fun regenerateProposalDay(index: Int) {
        val current = (_generateStatus.value as? WeekplanGenerateStatus.Proposal) ?: return
        val assignments = current.assignments.toMutableList()
        val target = assignments[index]
        if (target.isLocked) return

        viewModelScope.launch {
            val c = constraints.value
            val recipesMap = allRecipes.value

            // IDs der anderen Tage im Proposal
            val otherIds = assignments.filterIndexed { i, _ -> i != index }.map { it.recipeId }.toSet()

            // Bilanz ohne den zu ersetzenden Tag
            var meatCount = 0; var fishCount = 0; var vegCount = 0
            otherIds.forEach { id ->
                when (recipesMap[id]?.proteinType?.lowercase()) {
                    in listOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein") -> meatCount++
                    in listOf("fisch", "fish", "meeresfrüchte", "seafood") -> fishCount++
                    in listOf("vegetarisch", "vegetarian", "vegan") -> vegCount++
                }
            }

            val since = LocalDate.now().minusDays(c.maxRepeatDays.toLong())
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            val recentIds = recipeHistoryDao.getRecentRecipeIds(since).toSet()

            val allRecipesList = recipesMap.values.filter { it.deleted == 0 }
            val recencyFiltered = allRecipesList
                .filter { it.id !in recentIds && it.id !in otherIds && it.id != target.recipeId }
                .ifEmpty { allRecipesList.filter { it.id !in otherIds && it.id != target.recipeId } }
                .ifEmpty { allRecipesList }
            val available = applyRecipeFilters(recencyFiltered, c)

            val filtered = when {
                meatCount >= c.maxMeatPerWeek && fishCount >= c.maxFishPerWeek ->
                    available.filter { it.proteinType.lowercase() in listOf("vegetarisch", "vegetarian", "vegan") || it.proteinType.isBlank() }
                meatCount >= c.maxMeatPerWeek ->
                    available.filter { it.proteinType.lowercase() !in listOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein") }
                fishCount >= c.maxFishPerWeek ->
                    available.filter { it.proteinType.lowercase() !in listOf("fisch", "fish", "meeresfrüchte", "seafood") }
                else -> available
            }.ifEmpty { available }

            // Quick/Guest-Day berücksichtigen
            val day = days.value.find { it.planDate == target.date }
            val effortFiltered = when {
                day?.isQuickDay == 1 -> {
                    val quick = filtered.filter { it.effort.lowercase() in listOf("einfach", "easy", "schnell", "quick", "15min", "20min", "30min") }
                    quick.ifEmpty { filtered }
                }
                day?.isGuestDay == 1 -> {
                    val fancy = filtered.filter { it.effort.lowercase() in listOf("aufwendig", "elaborate", "gourmet", "fancy") }
                    fancy.ifEmpty { filtered }
                }
                else -> filtered
            }

            val chosen = effortFiltered.shuffled().firstOrNull() ?: return@launch
            assignments[index] = WeekplanAssignmentDto(
                date = target.date,
                recipeId = chosen.id,
                recipeName = chosen.name.ifBlank { chosen.slug },
            )
            val currentProposal = (_generateStatus.value as? WeekplanGenerateStatus.Proposal)
            _generateStatus.value = WeekplanGenerateStatus.Proposal(assignments, currentProposal?.warnings ?: emptyList())
        }
    }

    fun regenerateDay(dayId: String) {
        viewModelScope.launch {
            val day = days.value.find { it.id == dayId } ?: return@launch
            if (day.isSkipped == 1 || day.isLocked == 1) return@launch
            val c = constraints.value

            // Sammle alle aktuellen Rezept-IDs der Woche (außer dem zu ersetzenden Tag)
            val otherDayRecipeIds = days.value
                .filter { it.id != dayId }
                .flatMap { d -> weekplanDao.recipesForDay(d.id).map { it.recipeId } }
                .toSet()

            // Zähle aktuelle Bilanz (ohne den zu ersetzenden Tag)
            val recipesMap = allRecipes.value
            var meatCount = 0; var fishCount = 0; var vegCount = 0
            otherDayRecipeIds.forEach { id ->
                when (recipesMap[id]?.proteinType?.lowercase()) {
                    in listOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein") -> meatCount++
                    in listOf("fisch", "fish", "meeresfrüchte", "seafood") -> fishCount++
                    in listOf("vegetarisch", "vegetarian", "vegan") -> vegCount++
                }
            }

            val since = LocalDate.now().minusDays(c.maxRepeatDays.toLong())
                .format(DateTimeFormatter.ISO_LOCAL_DATE)
            val recentIds = recipeHistoryDao.getRecentRecipeIds(since).toSet()

            val allRecipesList = recipesMap.values.filter { it.deleted == 0 }
            val recencyFiltered = allRecipesList
                .filter { it.id !in recentIds && it.id !in otherDayRecipeIds }
                .ifEmpty { allRecipesList.filter { it.id !in otherDayRecipeIds } }
                .ifEmpty { allRecipesList }
            val available = applyRecipeFilters(recencyFiltered, c)

            // Constraint-basierte Auswahl
            val filtered = when {
                meatCount >= c.maxMeatPerWeek && fishCount >= c.maxFishPerWeek ->
                    available.filter { it.proteinType.lowercase() in listOf("vegetarisch", "vegetarian", "vegan") || it.proteinType.isBlank() }
                meatCount >= c.maxMeatPerWeek ->
                    available.filter { it.proteinType.lowercase() !in listOf("fleisch", "meat", "geflügel", "poultry", "rind", "schwein") }
                fishCount >= c.maxFishPerWeek ->
                    available.filter { it.proteinType.lowercase() !in listOf("fisch", "fish", "meeresfrüchte", "seafood") }
                else -> available
            }.ifEmpty { available }

            // Quick/Guest-Day berücksichtigen
            val effortFiltered = when {
                day.isQuickDay == 1 -> {
                    val quick = filtered.filter { it.effort.lowercase() in listOf("einfach", "easy", "schnell", "quick", "15min", "20min", "30min") }
                    quick.ifEmpty { filtered }
                }
                day.isGuestDay == 1 -> {
                    val fancy = filtered.filter { it.effort.lowercase() in listOf("aufwendig", "elaborate", "gourmet", "fancy") }
                    fancy.ifEmpty { filtered }
                }
                else -> filtered
            }

            val chosen = effortFiltered.shuffled().firstOrNull() ?: return@launch

            // Bestehende Rezepte des Tages entfernen
            weekplanDao.recipesForDay(dayId).forEach { repository.removeRecipe(it) }
            repository.addRecipe(dayId, chosen.id)
            recordHistory(chosen.id, day.planDate)
            syncScheduler.triggerOneShot()
        }
    }

    /**
     * Übernimmt die Rezepte der Vorwoche direkt in die Woche (wochenplan A17): gleiche Regeln
     * wie „Woche neu planen" — feste Rezepte und „Kein Kochen"-Tage bleiben, mit „Rückgängig".
     */
    fun repeatLastWeek() {
        viewModelScope.launch {
            val fmt = DateTimeFormatter.ISO_LOCAL_DATE
            val monday = mondayForOffset(_weekOffset.value)
            val previousDays = weekplanDao.getDaysBetween(
                monday.minusWeeks(1).format(fmt),
                monday.minusDays(1).format(fmt),
            )
            val window = planningWindow()
            val change = previousWeekChange(
                window = window,
                recipesByDay = repository.recipesForDays(window.map { it.id }).groupBy { it.weekplanDayId },
                previousDays = previousDays,
                previousRecipesByDay = repository.recipesForDays(previousDays.map { it.id })
                    .groupBy { it.weekplanDayId },
            )
            if (change.additions.isEmpty()) {
                _events.emit(WeekplanEvent.NoPreviousWeek)
                return@launch
            }
            val undo = repository.applyPlanChange(change)
            recordHistory(change.additions, window)
            syncScheduler.triggerOneShot()
            _events.emit(WeekplanEvent.Planned(change.additions.size, warning = null, undo = undo))
        }
    }

    private suspend fun recordHistory(additions: List<NewWeekplanEntry>, window: List<WeekplanDayEntity>) {
        val dateByDay = window.associate { it.id to it.planDate }
        additions.forEach { addition ->
            dateByDay[addition.dayId]?.let { recordHistory(addition.recipeId, it) }
        }
    }

    private suspend fun recordHistory(recipeId: String, planDate: String) {
        val entry = RecipeHistoryEntity(
            id = UUID.randomUUID().toString(),
            recipeId = recipeId,
            plannedDate = planDate,
            updatedAt = System.currentTimeMillis(),
            deleted = 0,
            dirty = 1,
        )
        recipeHistoryDao.upsertAll(listOf(entry))
    }

    suspend fun suggestItems(query: String): List<String> {
        if (query.length < 2) return emptyList()
        return try {
            apiFactory.api().suggestItems(query).suggestions
        } catch (_: Exception) {
            emptyList()
        }
    }
}
