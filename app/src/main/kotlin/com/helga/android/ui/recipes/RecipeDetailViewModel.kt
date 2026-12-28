package com.helga.android.ui.recipes

import androidx.compose.ui.res.stringResource
import com.helga.android.R
import com.helga.android.ui.common.UiText
import com.helga.android.ui.common.aiErrorText
import android.content.Context
import android.content.Intent
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.helga.android.data.local.entity.IngredientEntity
import com.helga.android.data.local.entity.InstructionEntity
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.local.entity.TagEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.model.NUTRITION_BASELINE_PORTIONS
import com.helga.android.data.model.RecipeNutrition
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.remote.dto.AiClassifyRequest
import com.helga.android.data.remote.dto.AiNutritionRequest
import com.helga.android.data.model.CookedLine
import com.helga.android.data.model.cookedLine
import com.helga.android.data.repository.CookedStatsRepository
import com.helga.android.data.repository.AiRepository
import com.helga.android.data.repository.RecipeRepository
import com.helga.android.data.repository.ShoppingRepository
import com.helga.android.data.repository.WeekplanRepository
import com.helga.android.data.sync.ServerReachabilityMonitor
import com.helga.android.data.sync.SyncScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject

data class RecipeDetailUiState(
    val recipe: RecipeEntity? = null,
    val ingredients: List<IngredientEntity> = emptyList(),
    val instructions: List<InstructionEntity> = emptyList(),
    val tags: List<TagEntity> = emptyList(),
    val isClassifying: Boolean = false,
    val classifyError: UiText? = null,
    val isCalculatingNutrition: Boolean = false,
    val nutritionError: UiText? = null,
)

@HiltViewModel
class RecipeDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: RecipeRepository,
    private val shoppingRepository: ShoppingRepository,
    private val weekplanRepository: WeekplanRepository,
    private val aiRepository: AiRepository,
    private val preferences: AppPreferences,
    private val syncScheduler: SyncScheduler,
    private val serverReachability: ServerReachabilityMonitor,
    cookedStatsRepository: CookedStatsRepository,
) : ViewModel() {

    val recipeId: String = checkNotNull(savedStateHandle["recipeId"])

    /** ki A3 — sperrt „Klassifizieren", statt den Fehler erst nach einem Versuch zu zeigen. */
    val serverReachable: StateFlow<Boolean?> = serverReachability.reachable

    init {
        serverReachability.checkAsync()
    }

    private val _classifyState = MutableStateFlow(false to (null as UiText?))
    private val _snackbarMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 1)
    val snackbarMessage = _snackbarMessage.asSharedFlow()

    private val _baseServings = MutableStateFlow(0)
    private val _servings = MutableStateFlow(0)
    val servings: StateFlow<Int> = _servings.asStateFlow()
    val baseServings: StateFlow<Int> = _baseServings.asStateFlow()
    val scaleFactor: StateFlow<Float> = combine(_servings, _baseServings) { s, base ->
        if (base > 0 && s > 0) s.toFloat() / base.toFloat() else 1f
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1f)

    private val _nutritionCalcState = MutableStateFlow(false to (null as UiText?))

    val uiState: StateFlow<RecipeDetailUiState> = combine(
        combine(
            repository.observeById(recipeId),
            repository.observeIngredients(recipeId),
            repository.observeInstructions(recipeId),
            repository.observeTags(recipeId),
            _classifyState,
        ) { recipe, ingredients, instructions, tags, (isClassifying, classifyError) ->
            RecipeDetailUiState(recipe, ingredients, instructions, tags, isClassifying, classifyError)
        },
        _nutritionCalcState,
    ) { state, (isCalculatingNutrition, nutritionError) ->
        state.copy(isCalculatingNutrition = isCalculatingNutrition, nutritionError = nutritionError)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecipeDetailUiState())

    /** Höchstens fünf Tags sichtbar (rezepte A16), angeheftete zuerst, der Rest hinter „+n“. */
    val shownTags: StateFlow<DetailTags> = combine(
        repository.observeTags(recipeId),
        repository.observeTagRows().map(::tagOverview),
        preferences.pinnedRecipeTags,
    ) { tags, overview, pinned -> detailTags(tags.map { it.name }, overview, pinned) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DetailTags(emptyList(), emptyList()))

    val serverUrl: StateFlow<String> = preferences.connection
        .map { it.serverUrl }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    val shoppingLists: StateFlow<List<ShoppingListEntity>> = shoppingRepository.observeLists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** „Zuletzt gekocht“ (rezepte A13); `null`, solange nichts geladen ist. */
    val cooked: StateFlow<CookedLine?> = cookedStatsRepository.observe(recipeId)
        .map { cookedLine(it, LocalDate.now()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _nutrition = MutableStateFlow<RecipeNutrition?>(null)
    val nutrition: StateFlow<RecipeNutrition?> = _nutrition.asStateFlow()

    init {
        viewModelScope.launch {
            uiState.filter { it.recipe != null }.first().recipe?.let { recipe ->
                val base = parseServings(recipe.recipeYield)
                if (base > 0) {
                    _baseServings.value = base
                    // Zuletzt gewählte Portionenzahl merken (rezepte A9), sonst Rezept-Standard.
                    _servings.value = recipe.lastServings.takeIf { it > 0 } ?: base
                }
                _nutrition.value = repository.getRecipeNutrition(recipe.id)
            }
        }
    }

    private fun parseServings(yieldStr: String): Int =
        Regex("""\d+""").find(yieldStr)?.value?.toIntOrNull() ?: 0

    fun setServings(n: Int) {
        val coerced = n.coerceIn(1, 99)
        _servings.value = coerced
        viewModelScope.launch {
            repository.updateLastServings(recipeId, coerced)
            syncScheduler.triggerOneShot()
        }
    }

    fun savePersonalNotes(notes: String) {
        viewModelScope.launch {
            repository.updatePersonalNotes(recipeId, notes)
            syncScheduler.triggerOneShot()
        }
    }

    fun toggleFavorite() {
        val recipe = uiState.value.recipe ?: return
        viewModelScope.launch {
            repository.toggleFavorite(recipe)
            syncScheduler.triggerOneShot()
        }
    }

    /** Sterne im Rezeptdetail (rezepte A11): ein Tipp auf den gesetzten Stern nimmt die Bewertung zurück. */
    fun rate(star: Int) {
        val recipe = uiState.value.recipe ?: return
        viewModelScope.launch {
            repository.setRating(recipe.id, nextRating(recipe.rating, star))
            syncScheduler.triggerOneShot()
        }
    }

    fun deleteRecipe(onDeleted: () -> Unit) {
        viewModelScope.launch {
            val recipe = repository.findById(recipeId) ?: return@launch
            repository.softDelete(recipe)
            syncScheduler.triggerOneShot()
            onDeleted()
        }
    }

    fun classify() {
        val state = uiState.value
        val recipe = state.recipe ?: return
        _classifyState.update { true to null }
        viewModelScope.launch {
            try {
                val req = AiClassifyRequest(
                    name = recipe.name,
                    description = recipe.description,
                    tags = state.tags.map { it.name },
                    ingredients = state.ingredients.map { it.food },
                )
                val result = aiRepository.classifyRecipe(req)
                repository.upsertLocal(
                    recipe.copy(
                        proteinType = result.proteinType.ifBlank { recipe.proteinType },
                        effort = result.effort.ifBlank { recipe.effort },
                        cuisine = result.cuisine.ifBlank { recipe.cuisine },
                        mealSlot = result.mealSlot.ifBlank { recipe.mealSlot },
                        seasonFit = result.seasonFit.ifBlank { recipe.seasonFit },
                    )
                )
                syncScheduler.triggerOneShot()
                _classifyState.update { false to null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _classifyState.update { false to e.aiErrorText(UiText.Res(R.string.recipe_classify_failed)) }
            }
        }
    }

    fun exportToShoppingList(listId: String) {
        viewModelScope.launch {
            repository.exportToShoppingList(recipeId, listId)
            syncScheduler.triggerOneShot()
        }
    }

    fun addToDefaultShoppingList(listName: String) {
        viewModelScope.launch {
            val listId = resolveDefaultListId() ?: return@launch
            repository.exportToShoppingList(recipeId, listId)
            syncScheduler.triggerOneShot()
            _snackbarMessage.tryEmit(UiText.Res(R.string.recipe_added_to_list, listOf(listName)))
        }
    }

    fun resolveDefaultListId(): String? {
        val preferred = shoppingLists.value.firstOrNull { it.isDefaultRecipe == 1 }
        return preferred?.id ?: shoppingLists.value.firstOrNull()?.id
    }

    // ── Wochenplan-Integration ────────────────────────────────────────────

    data class WeekplanDayWithRecipes(
        val day: WeekplanDayEntity,
        val recipeNames: List<String>,
    )

    private val _weekplanDays = MutableStateFlow<List<WeekplanDayWithRecipes>>(emptyList())
    val weekplanDays: StateFlow<List<WeekplanDayWithRecipes>> = _weekplanDays.asStateFlow()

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

    fun nextWeek() {
        _weekOffset.value++
        loadWeekplanDays()
    }

    fun prevWeek() {
        _weekOffset.value--
        loadWeekplanDays()
    }

    fun goToCurrentWeek() {
        _weekOffset.value = 0
        loadWeekplanDays()
    }

    fun loadWeekplanDays() {
        viewModelScope.launch {
            val monday = mondayForOffset(_weekOffset.value)
            val sunday = monday.plusDays(6)
            val fmt = DateTimeFormatter.ISO_LOCAL_DATE
            (0..6).forEach { offset ->
                weekplanRepository.getOrCreateDay(monday.plusDays(offset.toLong()).format(fmt))
            }
            syncScheduler.triggerOneShot()
            val days = weekplanRepository.observeDaysBetween(
                monday.format(fmt), sunday.format(fmt)
            ).first()
            val result = days.map { day ->
                val recipes = weekplanRepository.recipesForDay(day.id)
                val names = recipes.map { wr ->
                    repository.findById(wr.recipeId)?.name ?: wr.recipeId
                }
                WeekplanDayWithRecipes(day, names)
            }
            _weekplanDays.value = result
        }
    }

    fun addToWeekplanDay(dayId: String) {
        viewModelScope.launch {
            weekplanRepository.addRecipe(dayId, recipeId)
            syncScheduler.triggerOneShot()
            val recipe = uiState.value.recipe
            _snackbarMessage.tryEmit(UiText.Res(R.string.recipe_added_to_weekplan))
        }
    }

    fun shareRecipe(context: Context) {
        val state = uiState.value
        val recipe = state.recipe ?: return
        val text = buildString {
            appendLine("🍽️ ${recipe.name}")
            appendLine()
            if (recipe.description.isNotBlank()) {
                appendLine(recipe.description)
                appendLine()
            }
            if (state.ingredients.isNotEmpty()) {
                appendLine("📝 Zutaten:")
                state.ingredients.filter { it.deleted == 0 }.forEach { ing ->
                    append("• ")
                    if (ing.quantity > 0) {
                        val q = ing.quantity
                        append(if (q % 1.0 < 0.01) q.toInt().toString() else q.toString())
                        append(" ")
                    }
                    if (ing.unit.isNotBlank()) { append(ing.unit); append(" ") }
                    appendLine(ing.food)
                }
                appendLine()
            }
            if (state.instructions.isNotEmpty()) {
                appendLine("👨‍🍳 Zubereitung:")
                state.instructions.sortedBy { it.position }.forEachIndexed { i, step ->
                    appendLine("${i + 1}. ${step.text}")
                }
            }
            if (recipe.sourceUrl.isNotBlank()) {
                appendLine()
                appendLine("🔗 ${recipe.sourceUrl}")
            }
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, recipe.name)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }

    fun calculateNutritionWithAi() {
        val state = uiState.value
        val recipe = state.recipe ?: return
        _nutritionCalcState.update { true to null }
        viewModelScope.launch {
            try {
                val baseServings = _baseServings.value.takeIf { it > 0 } ?: NUTRITION_BASELINE_PORTIONS
                val scale = NUTRITION_BASELINE_PORTIONS.toDouble() / baseServings.toDouble()
                val ingredientLines = state.ingredients.filter { it.deleted == 0 }.map { ing ->
                    val scaledQty = ing.quantity * scale
                    val qtyStr = when {
                        scaledQty <= 0.0 -> ""
                        scaledQty % 1.0 < 0.01 -> scaledQty.toInt().toString()
                        else -> String.format(Locale.US, "%.1f", scaledQty)
                    }
                    listOf(qtyStr, ing.unit, ing.food).filter { it.isNotBlank() }.joinToString(" ")
                }
                val req = AiNutritionRequest(
                    name = recipe.name,
                    description = recipe.description,
                    ingredients = ingredientLines,
                    portions = NUTRITION_BASELINE_PORTIONS,
                )
                val result = aiRepository.estimateNutrition(req)
                repository.saveNutrition(
                    recipeId = recipeId,
                    kcal = result.kcal,
                    protein = result.protein,
                    fat = result.fat,
                    carbs = result.carbs,
                    source = "ai",
                )
                _nutrition.value = repository.getRecipeNutrition(recipeId)
                syncScheduler.triggerOneShot()
                _nutritionCalcState.update { false to null }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _nutritionCalcState.update { false to e.aiErrorText(UiText.Res(R.string.recipe_nutrition_calc_failed)) }
            }
        }
    }

    fun saveManualNutrition(kcal: Double, protein: Double, fat: Double, carbs: Double) {
        viewModelScope.launch {
            repository.saveNutrition(
                recipeId = recipeId,
                kcal = kcal, protein = protein, fat = fat, carbs = carbs,
                source = "manual",
            )
            _nutrition.value = repository.getRecipeNutrition(recipeId)
            syncScheduler.triggerOneShot()
        }
    }
}
