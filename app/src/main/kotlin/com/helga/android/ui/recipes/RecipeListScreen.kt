package com.helga.android.ui.recipes

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.helga.android.R
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.util.ImageUrls
import com.helga.android.ui.components.CreateFab
import com.helga.android.data.model.MealSlots
import com.helga.android.ui.components.SyncStatusIcon

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeListScreen(
    onRecipeClick: (id: String) -> Unit,
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit,
    onPhotoImportClick: () -> Unit,
    onMarkdownImportClick: () -> Unit,
    onAiGenerateClick: () -> Unit,
    onSettingsClick: () -> Unit,
    viewModel: RecipeListViewModel = hiltViewModel(),
) {
    val filter = viewModel.filter
    val recipes by filter.recipes.collectAsStateWithLifecycle()
    val selection by filter.selection.collectAsStateWithLifecycle()
    val hasRecipes by filter.hasRecipes.collectAsStateWithLifecycle()
    val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
    val serverUrl by viewModel.serverUrl.collectAsStateWithLifecycle()
    val unclassifiedCount by viewModel.unclassifiedCount.collectAsStateWithLifecycle()
    val unclassifiedRecipes by viewModel.unclassifiedRecipes.collectAsStateWithLifecycle()
    val uncategorizedRecipes by viewModel.uncategorizedRecipes.collectAsStateWithLifecycle()

    var showOverflowMenu by rememberSaveable { mutableStateOf(false) }
    // Welche Liste der Sammel-Dialog zeigt: 0 = keiner, 1 = alle nicht eingeordneten, 2 = nur ohne Kategorie.
    var bulkMode by rememberSaveable { mutableIntStateOf(0) }
    var classifyProgress by remember { mutableStateOf(0 to 0) }

    if (bulkMode != 0) {
        BulkClassifyDialog(
            unclassifiedRecipes = if (bulkMode == 2) uncategorizedRecipes else unclassifiedRecipes,
            isRunning = classifyProgress.first > 0,
            progress = classifyProgress,
            onConfirm = { selected ->
                viewModel.classifyBatch(selected) { current, total ->
                    classifyProgress = current to total
                }
                if (classifyProgress.first == classifyProgress.second) {
                    bulkMode = 0
                    classifyProgress = 0 to 0
                }
            },
            onDismiss = {
                bulkMode = 0
                classifyProgress = 0 to 0
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recipes_title)) },
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        SyncStatusIcon(syncStatus)
                    }
                    if (unclassifiedCount > 0) {
                        Box {
                            IconButton(onClick = { showOverflowMenu = !showOverflowMenu }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.recipe_actions))
                                Badge(modifier = Modifier.align(Alignment.TopEnd)) { Text(unclassifiedCount.toString()) }
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.recipes_classify_all, unclassifiedCount)) },
                                    onClick = {
                                        bulkMode = 1
                                        showOverflowMenu = false
                                    },
                                )
                            }
                        }
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.action_settings),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            CreateFab(
                onNewRecipe = onCreateClick,
                onAiGenerate = onAiGenerateClick,
                onUrlImport = onImportClick,
                onPhotoImport = onPhotoImportClick,
                onMarkdownImport = onMarkdownImportClick,
            )
        },
    ) { padding ->
        val focusManager = LocalFocusManager.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            RecipeSearchAndFilter(filter)
            val showUncategorizedHint = selection.categories.isNotEmpty() && uncategorizedRecipes.isNotEmpty()
            if (recipes.isEmpty()) {
                if (!hasRecipes) {
                    EmptyState(modifier = Modifier.weight(1f))
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        NoMatchingRecipes(onReset = filter::reset)
                        if (showUncategorizedHint) {
                            UncategorizedHint(uncategorizedRecipes.size) { bulkMode = 2 }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(recipes, key = { it.id }) { recipe ->
                        RecipeRow(
                            recipe = recipe,
                            serverUrl = serverUrl,
                            onClick = { onRecipeClick(recipe.id) },
                        )
                    }
                    if (showUncategorizedHint) {
                        item(key = "uncategorized-hint") {
                            UncategorizedHint(uncategorizedRecipes.size) { bulkMode = 2 }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UncategorizedHint(count: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(pluralStringResource(R.plurals.recipes_uncategorized_hint, count, count))
    }
}

@Composable
private fun RecipeRow(
    recipe: RecipeEntity,
    serverUrl: String,
    onClick: () -> Unit,
) {
    val imageUrl = remember(recipe.localImageUri, recipe.imagePath, serverUrl) {
        when {
            recipe.localImageUri.isNotBlank() -> recipe.localImageUri
            recipe.imagePath.isNotBlank() && serverUrl.isNotBlank() ->
                ImageUrls.serverImageUrl(serverUrl, recipe.imagePath)
            else -> null
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RecipeThumbnail(
                imageUrl = imageUrl,
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = recipe.name.ifBlank { recipe.slug },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        modifier = Modifier.weight(1f).basicMarquee(),
                    )
                    if (recipe.mealSlot == MealSlots.OTHER) {
                        Text("⚠️", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                val total = formatRecipeDuration(recipe.totalTime)
                if (total.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = total,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (recipe.rating > 0) {
                    Spacer(Modifier.height(2.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        repeat(recipe.rating) {
                            Icon(
                                imageVector = Icons.Filled.Star,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeThumbnail(
    imageUrl: String?,
) {
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(MaterialTheme.shapes.small),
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
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.recipes_empty),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.recipes_empty_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BulkClassifyDialog(
    unclassifiedRecipes: List<RecipeListViewModel.UnclassifiedRecipe>,
    isRunning: Boolean,
    progress: Pair<Int, Int>,
    onConfirm: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedRecipes by remember { mutableStateOf(unclassifiedRecipes.map { it.id }.toSet()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.recipes_classify_title)) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(androidx.compose.ui.res.pluralStringResource(R.plurals.recipes_unclassified_count, unclassifiedRecipes.size, unclassifiedRecipes.size),
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                if (isRunning) {
                    LinearProgressIndicator(
                        progress = { if (progress.second > 0) progress.first.toFloat() / progress.second else 0f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("${progress.first}/${progress.second}",
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        style = MaterialTheme.typography.labelSmall)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)) {
                        items(unclassifiedRecipes, key = { it.id }) { recipe ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = recipe.id in selectedRecipes,
                                    onCheckedChange = { checked ->
                                        selectedRecipes = if (checked) {
                                            selectedRecipes + recipe.id
                                        } else {
                                            selectedRecipes - recipe.id
                                        }
                                    },
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                                Text(recipe.name, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(selectedRecipes.toList()) },
                enabled = selectedRecipes.isNotEmpty() && !isRunning,
            ) {
                Text(if (isRunning) "Lädt..." else "Klassifizieren")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isRunning) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
