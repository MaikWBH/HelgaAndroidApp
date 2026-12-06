package com.helga.android.ui.weekplan

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.content.Context
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.helga.android.R
import com.helga.android.ui.components.DayMarkerChip
import com.helga.android.ui.components.MealSlots
import com.helga.android.ui.components.mealSlotLabel
import com.helga.android.ui.components.parseMarkerColor
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.util.ImageUrls
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.local.entity.WeekplanConstraintsEntity
import com.helga.android.data.local.entity.WeekplanDayEntity
import com.helga.android.data.local.entity.WeekplanDayMarkerEntity
import com.helga.android.data.local.entity.WeekplanExtraEntity
import com.helga.android.data.local.entity.WeekplanRecipeEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekplanScreen(
    bottomPadding: Dp = 0.dp,
    onAddRecipeForDay: (dayId: String) -> Unit,
    onNavigateToRecipe: (recipeId: String) -> Unit,
    onNavigateToSettings: () -> Unit = {},
    viewModel: WeekplanViewModel = hiltViewModel(),
) {
    val days by viewModel.days.collectAsStateWithLifecycle()
    val weekplanRecipes by viewModel.weekplanRecipes.collectAsStateWithLifecycle()
    val weekplanExtras by viewModel.weekplanExtras.collectAsStateWithLifecycle()
    val allRecipes by viewModel.allRecipes.collectAsStateWithLifecycle()
    val shoppingLists by viewModel.shoppingLists.collectAsStateWithLifecycle()
    val defaultShoppingListId by viewModel.defaultShoppingListId.collectAsStateWithLifecycle()
    val exportPreview by viewModel.exportPreview.collectAsStateWithLifecycle()
    val selectedDayId by viewModel.selectedDayId.collectAsStateWithLifecycle()
    val daySummaries by viewModel.daySummaries.collectAsStateWithLifecycle()
    val weekRecipes by viewModel.weekRecipes.collectAsStateWithLifecycle()
    val weekExtras by viewModel.weekExtras.collectAsStateWithLifecycle()
    val weekMarkers by viewModel.weekMarkers.collectAsStateWithLifecycle()
    val allMarkers by viewModel.allMarkers.collectAsStateWithLifecycle()
    val constraints by viewModel.constraints.collectAsStateWithLifecycle()
    val planPreview by viewModel.planPreview.collectAsStateWithLifecycle()
    val serverUrl by viewModel.serverUrl.collectAsStateWithLifecycle()
    val weekOffset by viewModel.weekOffset.collectAsStateWithLifecycle()
    val weekLabel by viewModel.weekLabel.collectAsStateWithLifecycle()
    val feedbackMap by viewModel.feedbackForSelectedDay.collectAsStateWithLifecycle()
    val weekBalance by viewModel.weekBalance.collectAsStateWithLifecycle()
    val weekNutrition by viewModel.weekNutrition.collectAsStateWithLifecycle()
    val userAllergies by viewModel.userAllergies.collectAsStateWithLifecycle()
    val canExtendWeek by viewModel.canExtendWeek.collectAsStateWithLifecycle()
    val detachable by viewModel.detachableDay.collectAsStateWithLifecycle()
    var exportPicker by remember { mutableStateOf<String?>(null) }
    var showCreateSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var skipConfirmDay by remember { mutableStateOf<WeekplanDayEntity?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val recipeById: (String) -> RecipeEntity? = { id -> allRecipes[id] }

    LaunchedEffect(weekOffset) { viewModel.ensureWeek() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            // Neue Meldung ersetzt die alte, statt sich hinten anzustellen.
            snackbarHostState.currentSnackbarData?.dismiss()
            launch {
                val undo = event.undo
                val result = snackbarHostState.showSnackbar(
                    message = weekplanEventMessage(context, event),
                    actionLabel = undo?.let { context.getString(R.string.weekplan_undo) },
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed && undo != null) viewModel.undo(undo)
            }
        }
    }

    val pendingExportDayId = exportPicker
    if (pendingExportDayId != null) {
        ShoppingListPickerDialog(
            lists = shoppingLists,
            defaultListId = defaultShoppingListId,
            onConfirm = { listId, servings ->
                viewModel.startExportPreview(pendingExportDayId, listId, servings)
                exportPicker = null
            },
            onDismiss = { exportPicker = null },
        )
    }

    exportPreview?.let { preview ->
        ExportPreviewDialog(
            preview = preview,
            onToggle = viewModel::toggleExportItem,
            onConfirm = viewModel::confirmExportPreview,
            onDismiss = viewModel::cancelExportPreview,
        )
    }

    val confirmSkipDay = skipConfirmDay
    if (confirmSkipDay != null) {
        AlertDialog(
            onDismissRequest = { skipConfirmDay = null },
            title = { Text(stringResource(R.string.weekplan_skip_confirm_title)) },
            text = { Text(stringResource(R.string.weekplan_skip_confirm_text)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.toggleSkipped(confirmSkipDay)
                    skipConfirmDay = null
                }) {
                    Text(stringResource(R.string.weekplan_skip_confirm_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { skipConfirmDay = null }) {
                    Text(stringResource(R.string.weekplan_skip_confirm_cancel))
                }
            },
        )
    }

    if (showCreateSheet) {
        CreatePlanSheet(
            preview = planPreview,
            constraints = constraints,
            allergies = userAllergies,
            onCreate = { mode, rules ->
                showCreateSheet = false
                viewModel.createPlan(mode, rules)
            },
            onDismiss = { showCreateSheet = false },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.weekplan_title)) },
                actions = {
                    IconButton(onClick = { showCreateSheet = true }) {
                        Icon(
                            imageVector = Icons.Filled.Restaurant,
                            contentDescription = stringResource(R.string.weekplan_generate),
                        )
                    }
                    IconButton(onClick = { exportPicker = "all" }) {
                        Icon(
                            imageVector = Icons.Filled.ShoppingCart,
                            contentDescription = stringResource(R.string.weekplan_export_week),
                        )
                    }
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.weekplan_more),
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.weekplan_repeat_last_week)) },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.repeatLastWeek()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.settings_title)) },
                                leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                onClick = {
                                    showOverflowMenu = false
                                    onNavigateToSettings()
                                },
                            )
                        }
                    }
                },
            )
        },
        // Über der Navigationsleiste halten, sonst liegt „Rückgängig" dahinter (Review A17)
        snackbarHost = { SnackbarHost(snackbarHostState, modifier = Modifier.padding(bottom = bottomPadding)) },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp + bottomPadding),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "week_nav") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = viewModel::prevWeek) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.weekplan_prev_week),
                            )
                        }
                        Text(
                            text = weekLabel,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleSmall,
                            textAlign = TextAlign.Center,
                        )
                        if (weekOffset != 0) {
                            TextButton(onClick = viewModel::goToCurrentWeek) {
                                Text(stringResource(R.string.weekplan_today))
                            }
                        }
                        IconButton(onClick = viewModel::nextWeek) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = stringResource(R.string.weekplan_next_week),
                            )
                        }
                    }
                }
                item(key = "week_balance") {
                    val total = weekBalance.meat + weekBalance.fish + weekBalance.veg + weekBalance.other
                    if (total > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("🥩 ${weekBalance.meat}", style = MaterialTheme.typography.labelMedium)
                            Text("🐟 ${weekBalance.fish}", style = MaterialTheme.typography.labelMedium)
                            Text("🥬 ${weekBalance.veg}", style = MaterialTheme.typography.labelMedium)
                            if (weekBalance.other > 0) {
                                Text(
                                    text = "❓ ${weekBalance.other}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (weekBalance.other > 2)
                                        MaterialTheme.colorScheme.error
                                    else
                                        MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
                item(key = "week_nutrition") {
                    val nutrition = weekNutrition
                    if (nutrition != null && nutrition.totalRecipes > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "🔥 Ø ${nutrition.weekAvgKcal.toInt()} kcal/Tag",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
                items(days, key = { it.id }) { day ->
                    val isSelected = day.id == selectedDayId
                    // Im ausgewählten Zustand die live editierbaren Listen, sonst die Wochen-Übersicht
                    val dayRecipes = if (isSelected) weekplanRecipes else (weekRecipes[day.id] ?: emptyList())
                    val dayExtras = if (isSelected) weekplanExtras else (weekExtras[day.id] ?: emptyList())
                    val summary = daySummaries[day.id]

                    DayCard(
                        day = day,
                        isSelected = isSelected,
                        weekplanRecipes = dayRecipes,
                        weekplanExtras = dayExtras,
                        dayMarkers = weekMarkers[day.id] ?: emptyList(),
                        allMarkers = allMarkers,
                        recipeCount = summary?.recipeCount ?: 0,
                        extraCount = summary?.extraCount ?: 0,
                        recipeById = recipeById,
                        serverUrl = serverUrl,
                        onSelect = { viewModel.selectDay(day.id) },
                        onNoteChange = { note -> viewModel.updateNote(day.id, note) },
                        onAddRecipe = { onAddRecipeForDay(day.id) },
                        onRemoveRecipe = viewModel::removeRecipe,
                        onAddExtra = { text -> viewModel.addExtra(day.id, text) },
                        onRemoveExtra = viewModel::removeExtra,
                        onSuggestExtra = viewModel::suggestItems,
                        onExport = { exportPicker = day.id },
                        onNavigateToRecipe = onNavigateToRecipe,
                        onToggleQuick = { viewModel.toggleQuickDay(day) },
                        onToggleGuest = { viewModel.toggleGuestDay(day) },
                        onToggleSkip = {
                            if (day.isSkipped == 0 && (summary?.recipeCount ?: 0) > 0) {
                                skipConfirmDay = day
                            } else {
                                viewModel.toggleSkipped(day)
                            }
                        },
                        onToggleRecipeLock = viewModel::toggleRecipeLock,
                        onSwapRecipe = viewModel::swapRecipe,
                        onMoveRecipe = { entry -> viewModel.moveToNextWeek(entry, day.planDate) },
                        feedbackMap = feedbackMap,
                        onFeedback = { recipeId, liked -> viewModel.setFeedback(recipeId, day.planDate, liked) },
                        onSetMealSlot = viewModel::setMealSlot,
                        onToggleMarker = { markerId -> viewModel.toggleMarkerOnDay(day.id, markerId) },
                    )
                }
                if (canExtendWeek || detachable != null) {
                    item(key = "add_day") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (canExtendWeek) {
                                OutlinedButton(
                                    onClick = viewModel::addDayToWeek,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    // Dekorativ: der Text daneben nennt die Aktion
                                    Icon(Icons.Filled.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.weekplan_add_day))
                                }
                            }
                            detachable?.let { lastDay ->
                                OutlinedButton(
                                    onClick = { viewModel.detachDay(lastDay) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    // Dekorativ: der Text daneben nennt die Aktion
                                    Icon(Icons.Filled.Remove, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text(stringResource(R.string.weekplan_detach_day))
                                }
                            }
                        }
                    }
                }
            }

        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DayCard(
    day: WeekplanDayEntity,
    isSelected: Boolean,
    weekplanRecipes: List<WeekplanRecipeEntity>,
    weekplanExtras: List<WeekplanExtraEntity>,
    dayMarkers: List<WeekplanDayMarkerEntity>,
    allMarkers: List<WeekplanDayMarkerEntity>,
    recipeCount: Int,
    extraCount: Int,
    recipeById: (String) -> RecipeEntity?,
    serverUrl: String,
    onSelect: () -> Unit,
    onNoteChange: (String) -> Unit,
    onAddRecipe: () -> Unit,
    onRemoveRecipe: (WeekplanRecipeEntity) -> Unit,
    onAddExtra: (String) -> Unit,
    onRemoveExtra: (WeekplanExtraEntity) -> Unit,
    onSuggestExtra: suspend (String) -> List<String>,
    onExport: () -> Unit,
    onNavigateToRecipe: (String) -> Unit,
    onToggleQuick: () -> Unit,
    onToggleGuest: () -> Unit,
    onToggleSkip: () -> Unit,
    onToggleRecipeLock: (WeekplanRecipeEntity) -> Unit,
    onSwapRecipe: (WeekplanRecipeEntity) -> Unit,
    onMoveRecipe: (WeekplanRecipeEntity) -> Unit,
    feedbackMap: Map<String, Int>,
    onFeedback: (recipeId: String, liked: Int) -> Unit,
    onSetMealSlot: (WeekplanRecipeEntity, String) -> Unit,
    onToggleMarker: (markerId: String) -> Unit,
) {
    val date = remember(day.planDate) {
        runCatching { LocalDate.parse(day.planDate, DateTimeFormatter.ISO_LOCAL_DATE) }.getOrNull()
    }
    val dayLabel = remember(date) {
        date?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.getDefault())
            ?.replaceFirstChar { it.uppercase() } ?: day.planDate
    }
    val dateLabel = remember(date) {
        date?.format(DateTimeFormatter.ofPattern("dd.MM.")) ?: ""
    }

    Card(
        onClick = onSelect,
        modifier = Modifier.fillMaxWidth(),
        colors = if (isSelected) CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ) else CardDefaults.cardColors(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(text = dayLabel, style = MaterialTheme.typography.titleMedium)
                        if (day.isQuickDay == 1) {
                            Text("⚡", style = MaterialTheme.typography.bodySmall)
                        }
                        if (day.isGuestDay == 1) {
                            Text("👥", style = MaterialTheme.typography.bodySmall)
                        }
                        if (day.isSkipped == 1) {
                            Text(
                                text = "🚫 " + stringResource(R.string.weekplan_skip_badge),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (dateLabel.isNotBlank()) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (dayMarkers.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            dayMarkers.forEach { marker ->
                                DayMarkerChip(name = marker.name, color = marker.color)
                            }
                        }
                    }
                }
                if (isSelected) {
                    IconButton(onClick = onToggleQuick) {
                        Text(
                            text = "⚡",
                            color = if (day.isQuickDay == 1) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        )
                    }
                    IconButton(onClick = onToggleGuest) {
                        Text(
                            text = "👥",
                            color = if (day.isGuestDay == 1) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        )
                    }
                    IconButton(onClick = onToggleSkip) {
                        Text(
                            text = "🚫",
                            color = if (day.isSkipped == 1) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        )
                    }
                    IconButton(onClick = onExport) {
                        Icon(
                            imageVector = Icons.Filled.ShoppingCart,
                            contentDescription = stringResource(R.string.weekplan_export_day),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (isSelected) {
                Spacer(Modifier.height(8.dp))
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))

                weekplanRecipes.forEach { entry ->
                    val recipe = recipeById(entry.recipeId)
                    val imageUrl = remember(recipe?.localImageUri, recipe?.imagePath, serverUrl) {
                        val localUri = recipe?.localImageUri.orEmpty()
                        val path = recipe?.imagePath.orEmpty()
                        when {
                            localUri.isNotBlank() -> localUri
                            path.isNotBlank() && serverUrl.isNotBlank() ->
                                ImageUrls.serverImageUrl(serverUrl, path)
                            else -> null
                        }
                    }
                    RecipeItemRow(
                        name = recipe?.name?.ifBlank { recipe.slug } ?: entry.recipeId,
                        imageUrl = imageUrl,
                        liked = feedbackMap[entry.recipeId] ?: 0,
                        mealSlot = entry.mealSlot,
                        locked = entry.isLocked == 1,
                        onNavigate = { onNavigateToRecipe(entry.recipeId) },
                        onToggleLock = { onToggleRecipeLock(entry) },
                        onSwap = { onSwapRecipe(entry) },
                        onMoveToNextWeek = { onMoveRecipe(entry) },
                        onRemove = { onRemoveRecipe(entry) },
                        onThumbUp = { onFeedback(entry.recipeId, 1) },
                        onThumbDown = { onFeedback(entry.recipeId, -1) },
                        onMealSlotChange = { onSetMealSlot(entry, it) },
                    )
                }

                weekplanExtras.forEach { extra ->
                    ExtraChip(
                        text = extra.itemText,
                        onRemove = { onRemoveExtra(extra) },
                    )
                }

                if (weekplanRecipes.isNotEmpty() || weekplanExtras.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                }

                var noteText by remember(day.id) { mutableStateOf(day.note) }

                DisposableEffect(day.id) {
                    onDispose { onNoteChange(noteText) }
                }

                var extraInput by remember { mutableStateOf("") }
                var extraSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }

                LaunchedEffect(extraInput) {
                    if (extraInput.length >= 2) {
                        kotlinx.coroutines.delay(300)
                        extraSuggestions = onSuggestExtra(extraInput)
                    } else {
                        extraSuggestions = emptyList()
                    }
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.weekplan_note_label)) },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { onNoteChange(noteText) }
                    ),
                )

                Spacer(Modifier.height(8.dp))

                if (extraSuggestions.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        items(extraSuggestions, key = { it }) { suggestion ->
                            SuggestionChip(
                                onClick = {
                                    onAddExtra(suggestion)
                                    extraInput = ""
                                    extraSuggestions = emptyList()
                                },
                                label = { Text(suggestion) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = extraInput,
                        onValueChange = { extraInput = it },
                        label = { Text(stringResource(R.string.weekplan_extra_hint)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = {
                            onAddExtra(extraInput)
                            extraInput = ""
                            extraSuggestions = emptyList()
                        }),
                    )
                    IconButton(
                        onClick = {
                            onAddExtra(extraInput)
                            extraInput = ""
                            extraSuggestions = emptyList()
                        },
                        enabled = extraInput.isNotBlank(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.weekplan_extra_add))
                    }
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.weekplan_markers_title),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (allMarkers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.weekplan_markers_empty_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        allMarkers.forEach { marker ->
                            val isAssigned = dayMarkers.any { it.id == marker.id }
                            FilterChip(
                                selected = isAssigned,
                                onClick = { onToggleMarker(marker.id) },
                                label = { Text(marker.name) },
                                leadingIcon = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(parseMarkerColor(marker.color)),
                                    )
                                },
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                TextButton(
                    onClick = onAddRecipe,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.weekplan_add_recipe))
                }
            } else if (weekplanRecipes.isNotEmpty() || weekplanExtras.isNotEmpty() || day.note.isNotBlank()) {
                Spacer(Modifier.height(6.dp))

                weekplanRecipes.forEach { entry ->
                    val recipe = recipeById(entry.recipeId)
                    val imageUrl = remember(recipe?.localImageUri, recipe?.imagePath, serverUrl) {
                        val localUri = recipe?.localImageUri.orEmpty()
                        val path = recipe?.imagePath.orEmpty()
                        when {
                            localUri.isNotBlank() -> localUri
                            path.isNotBlank() && serverUrl.isNotBlank() ->
                                ImageUrls.serverImageUrl(serverUrl, path)
                            else -> null
                        }
                    }
                    DayPreviewRecipeRow(
                        name = recipe?.name?.ifBlank { recipe.slug } ?: entry.recipeId,
                        imageUrl = imageUrl,
                        mealSlot = entry.mealSlot,
                        locked = entry.isLocked == 1,
                        onNavigate = { onNavigateToRecipe(entry.recipeId) },
                        onToggleLock = { onToggleRecipeLock(entry) },
                        onSwap = { onSwapRecipe(entry) },
                        onMoveToNextWeek = { onMoveRecipe(entry) },
                    )
                }

                weekplanExtras.forEach { extra ->
                    Text(
                        text = "– ${extra.itemText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 1.dp),
                    )
                }

                if (day.note.isNotBlank()) {
                    Row(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("📝", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = day.note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Mahlzeiten-Tag je Wochenplan-Eintrag (wochenplan A14) — dezente Material-3-Tonfarbe je
 * Mahlzeitentyp, aber nie Farbe allein: Textlabel ist immer mit dabei (ux-accessibility
 * Regel 7). Ohne [onMealSlotChange] rein lesend (Wochenübersicht), sonst öffnet Tippen eine
 * Auswahl.
 */
@Composable
private fun MealSlotBadge(mealSlot: String, onMealSlotChange: ((String) -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    val color = when (mealSlot) {
        MealSlots.BREAKFAST -> MaterialTheme.colorScheme.tertiaryContainer
        MealSlots.LUNCH -> MaterialTheme.colorScheme.primaryContainer
        MealSlots.DINNER -> MaterialTheme.colorScheme.secondaryContainer
        MealSlots.SNACK -> MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
    }
    val label = if (mealSlot.isBlank()) stringResource(R.string.weekplan_meal_slot_none) else mealSlotLabel(mealSlot)

    Box {
        Surface(
            color = color,
            shape = RoundedCornerShape(4.dp),
            modifier = if (onMealSlotChange != null) Modifier.clickable { expanded = true } else Modifier,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        if (onMealSlotChange != null) {
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                listOf(MealSlots.BREAKFAST, MealSlots.LUNCH, MealSlots.DINNER, MealSlots.SNACK).forEach { slot ->
                    DropdownMenuItem(
                        text = { Text(mealSlotLabel(slot)) },
                        onClick = { onMealSlotChange(slot); expanded = false },
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.weekplan_meal_slot_none)) },
                    onClick = { onMealSlotChange(""); expanded = false },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeItemRow(
    name: String,
    imageUrl: String?,
    liked: Int,
    mealSlot: String,
    locked: Boolean,
    onNavigate: () -> Unit,
    onToggleLock: () -> Unit,
    onSwap: () -> Unit,
    onMoveToNextWeek: () -> Unit,
    onRemove: () -> Unit,
    onThumbUp: () -> Unit,
    onThumbDown: () -> Unit,
    onMealSlotChange: (String) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onNavigate),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Restaurant,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
            )
            MealSlotBadge(mealSlot = mealSlot, onMealSlotChange = onMealSlotChange)
            // Vier 48-dp-Knöpfe passen auf schmalen Handys (360 dp) nicht in eine Zeile:
            // umbrechen statt den Tausch-Knopf zu quetschen (Review A17)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    onClick = onThumbUp,
                ) {
                    Text(
                        text = "👍",
                        color = if (liked == 1) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                }
                IconButton(
                    onClick = onThumbDown,
                ) {
                    Text(
                        text = "👎",
                        color = if (liked == -1) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                    )
                }
                RecipePlanActions(
                    locked = locked,
                    onToggleLock = onToggleLock,
                    onSwap = onSwap,
                    onMoveToNextWeek = onMoveToNextWeek,
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.weekplan_remove_recipe),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayPreviewRecipeRow(
    name: String,
    imageUrl: String?,
    mealSlot: String,
    locked: Boolean,
    onNavigate: () -> Unit,
    onToggleLock: () -> Unit,
    onSwap: () -> Unit,
    onMoveToNextWeek: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onNavigate),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(6.dp)),
        ) {
            if (imageUrl != null) {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(imageUrl)
                        .crossfade(true)
                        .build(),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Restaurant,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // Marke unter dem Namen statt daneben: bei 360 dp bleiben neben drei 48-dp-Knöpfen sonst
        // rund 30 dp für den Namen (Review A18/A19)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (mealSlot.isNotBlank()) {
                MealSlotBadge(mealSlot = mealSlot, onMealSlotChange = null)
            }
        }
        RecipePlanActions(
            locked = locked,
            onToggleLock = onToggleLock,
            onSwap = onSwap,
            onMoveToNextWeek = onMoveToNextWeek,
        )
    }
}

/**
 * Schloss, Tausch- und Verschiebe-Knopf je Rezept (wochenplan A17/A19). Tauschen gibt es nur für
 * lose Rezepte; Verschieben immer, denn das Schloss schützt nur vor dem Planer. Muss in einer
 * `Row` oder `FlowRow` stehen.
 */
@Composable
private fun RecipePlanActions(
    locked: Boolean,
    onToggleLock: () -> Unit,
    onSwap: () -> Unit,
    onMoveToNextWeek: () -> Unit,
) {
    IconButton(onClick = onToggleLock) {
        Icon(
            imageVector = if (locked) Icons.Filled.Lock else Icons.Filled.LockOpen,
            contentDescription = stringResource(
                if (locked) R.string.weekplan_unlock_recipe else R.string.weekplan_lock_recipe
            ),
            tint = if (locked) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        )
    }
    if (!locked) {
        IconButton(onClick = onSwap) {
            Icon(
                imageVector = Icons.Filled.Autorenew,
                contentDescription = stringResource(R.string.weekplan_swap_recipe),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
    IconButton(onClick = onMoveToNextWeek) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = stringResource(R.string.weekplan_move_next_week),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun ExtraChip(text: String, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "– $text",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(R.string.weekplan_extra_remove),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ShoppingListPickerDialog(
    lists: List<ShoppingListEntity>,
    defaultListId: String,
    onConfirm: (String, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var servings by remember { mutableIntStateOf(2) }
    var selectedListId by remember { mutableStateOf(defaultListId.ifBlank { lists.firstOrNull()?.id.orEmpty() }) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.weekplan_pick_list)) },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(stringResource(R.string.weekplan_servings), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (servings > 1) servings-- }) {
                            Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.servings_decrease))
                        }
                        Text("$servings", style = MaterialTheme.typography.titleMedium)
                        IconButton(onClick = { if (servings < 12) servings++ }) {
                            Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.servings_increase))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                if (lists.isEmpty()) {
                    Text(stringResource(R.string.weekplan_no_lists))
                } else {
                    lists.forEach { list ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedListId = list.id }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = list.id == selectedListId, onClick = { selectedListId = list.id })
                            Text(list.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedListId, servings) },
                enabled = selectedListId.isNotBlank(),
            ) {
                Text(stringResource(R.string.weekplan_export_preview_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.recipe_delete_confirm_cancel))
            }
        },
    )
}

@Composable
private fun ExportPreviewDialog(
    preview: ExportPreviewState,
    onToggle: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.weekplan_export_preview_title)) },
        text = {
            if (preview.items.isEmpty()) {
                Text(stringResource(R.string.weekplan_export_preview_empty))
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
                    items(preview.items, key = { it.key }) { item ->
                        val checked = item.key !in preview.deselected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggle(item.key) }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { onToggle(item.key) })
                            Column {
                                val label = buildString {
                                    if (item.quantity > 0) {
                                        val q = item.quantity
                                        append(if (q % 1.0 < 0.01) q.toInt().toString() else "%.1f".format(q))
                                        append(" ")
                                    }
                                    if (item.unit.isNotBlank()) { append(item.unit); append(" ") }
                                    append(item.name)
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        textDecoration = if (checked) TextDecoration.None else TextDecoration.LineThrough,
                                    ),
                                    color = if (checked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (item.recipeName.isNotBlank()) {
                                    Text(
                                        text = item.recipeName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = preview.items.size > preview.deselected.size) {
                Text(stringResource(R.string.weekplan_export_preview_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.recipe_delete_confirm_cancel))
            }
        },
    )
}

/** Text der Hinweisleiste je Ereignis (wochenplan A17). */
private fun weekplanEventMessage(context: Context, event: WeekplanEvent): String = when (event) {
    is WeekplanEvent.Planned -> buildString {
        append(context.resources.getQuantityString(R.plurals.weekplan_planned, event.count, event.count))
        event.warning?.let { append("\n").append(it) }
    }
    is WeekplanEvent.Swapped -> context.getString(R.string.weekplan_swapped, event.recipeName)
    is WeekplanEvent.Moved -> context.getString(
        R.string.weekplan_moved,
        LocalDate.parse(event.targetDate)
            .format(DateTimeFormatter.ofPattern("EEEE, dd.MM.", Locale.getDefault())),
    )
    WeekplanEvent.NothingToPlan -> context.getString(R.string.weekplan_nothing_to_plan)
    WeekplanEvent.NoRecipes -> context.getString(R.string.weekplan_no_recipes_error)
    WeekplanEvent.NoAlternative -> context.getString(R.string.weekplan_no_alternative)
    WeekplanEvent.NoPreviousWeek -> context.getString(R.string.weekplan_no_previous_week)
}

/**
 * Auswahl vor dem Planen (wochenplan A17): schützt vor versehentlichem Generieren. Die Regler
 * liegen eingeklappt hinter „Regeln anpassen"; Änderungen gelten für diesen Lauf und werden
 * beim Erstellen gespeichert, „Abbrechen" verwirft sie.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreatePlanSheet(
    preview: PlanPreview,
    constraints: WeekplanConstraintsEntity,
    allergies: List<String>,
    onCreate: (PlanMode, WeekplanConstraintsEntity) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(constraints) { mutableStateOf(constraints) }
    var rulesExpanded by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.weekplan_generate),
                style = MaterialTheme.typography.titleMedium,
            )
            PlanModeButton(
                title = stringResource(R.string.weekplan_create_fill),
                hint = if (preview.freeDays > 0) {
                    pluralStringResource(R.plurals.weekplan_create_fill_hint, preview.freeDays, preview.freeDays)
                } else {
                    stringResource(R.string.weekplan_create_fill_none)
                },
                enabled = preview.freeDays > 0,
                primary = true,
                onClick = { onCreate(PlanMode.FILL_EMPTY, draft) },
            )
            PlanModeButton(
                title = stringResource(R.string.weekplan_create_replan),
                hint = buildString {
                    append(pluralStringResource(R.plurals.weekplan_create_replan_hint, preview.replanDays, preview.replanDays))
                    if (preview.lockedRecipes > 0) {
                        append(" · ")
                        append(pluralStringResource(R.plurals.weekplan_create_locked_hint, preview.lockedRecipes, preview.lockedRecipes))
                    }
                },
                enabled = preview.replanDays > 0,
                primary = false,
                onClick = { onCreate(PlanMode.REPLAN, draft) },
            )
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { rulesExpanded = !rulesExpanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.weekplan_rules), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = stringResource(
                            R.string.weekplan_rules_summary,
                            draft.maxMeatPerWeek,
                            draft.maxFishPerWeek,
                            draft.minVegetarianPerWeek,
                            draft.maxKcalPerPortion,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (rulesExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null, // Zustand ergibt sich aus dem sichtbaren Inhalt
                )
            }
            if (rulesExpanded) {
                ConstraintsEditor(value = draft, allergies = allergies, onChange = { draft = it })
            }
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.recipe_delete_confirm_cancel))
            }
        }
    }
}

@Composable
private fun PlanModeButton(
    title: String,
    hint: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
) {
    val content: @Composable RowScope.() -> Unit = {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(hint, style = MaterialTheme.typography.bodySmall)
        }
    }
    if (primary) {
        Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), content = content)
    } else {
        OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/** Regler ohne eigenen Zustand: jede Änderung geht als neue Entity an [onChange]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConstraintsEditor(
    value: WeekplanConstraintsEntity,
    allergies: List<String>,
    onChange: (WeekplanConstraintsEntity) -> Unit,
) {
    val selectedAllergens = remember(value.excludeAllergens) { parseAllergenJson(value.excludeAllergens) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        RuleSlider(stringResource(R.string.weekplan_max_meat), value.maxMeatPerWeek, 0..7) {
            onChange(value.copy(maxMeatPerWeek = it))
        }
        RuleSlider(stringResource(R.string.weekplan_max_fish), value.maxFishPerWeek, 0..7) {
            onChange(value.copy(maxFishPerWeek = it))
        }
        RuleSlider(stringResource(R.string.weekplan_min_veg), value.minVegetarianPerWeek, 0..7) {
            onChange(value.copy(minVegetarianPerWeek = it))
        }
        RuleSlider(stringResource(R.string.weekplan_max_repeat), value.maxRepeatDays, 7..28) {
            onChange(value.copy(maxRepeatDays = it))
        }
        RuleSlider(stringResource(R.string.weekplan_max_kcal), value.maxKcalPerPortion, 300..1200, step = 50) {
            onChange(value.copy(maxKcalPerPortion = it))
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(stringResource(R.string.weekplan_prefer_organic), style = MaterialTheme.typography.bodyMedium)
            Switch(
                checked = value.preferOrganic == 1,
                onCheckedChange = { onChange(value.copy(preferOrganic = if (it) 1 else 0)) },
            )
        }
        if (allergies.isNotEmpty()) {
            Text(stringResource(R.string.weekplan_exclude_allergens), style = MaterialTheme.typography.bodyMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                allergies.forEach { allergen ->
                    val selected = allergen in selectedAllergens
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val updated = if (selected) selectedAllergens - allergen else selectedAllergens + allergen
                            onChange(value.copy(excludeAllergens = allergenJson(updated)))
                        },
                        label = { Text(allergen) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RuleSlider(label: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text("$label: $value", style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
