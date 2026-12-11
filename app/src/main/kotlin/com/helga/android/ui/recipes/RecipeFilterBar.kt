package com.helga.android.ui.recipes

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.helga.android.R
import com.helga.android.data.model.RecipeCategory

private const val SHEET_NONE = 0
private const val SHEET_FILTER = 1
private const val SHEET_TAGS = 2

@StringRes
internal fun RecipeCategory.labelRes(): Int = when (this) {
    RecipeCategory.MEAT -> R.string.recipes_category_meat
    RecipeCategory.FISH -> R.string.recipes_category_fish
    RecipeCategory.VEGETARIAN -> R.string.recipes_category_vegetarian
    RecipeCategory.VEGAN -> R.string.recipes_category_vegan
}

@StringRes
private fun SortOrder.labelRes(): Int = when (this) {
    SortOrder.NAME -> R.string.recipes_sort_name
    SortOrder.RATING -> R.string.recipes_sort_rating
    SortOrder.UPDATED -> R.string.recipes_sort_updated
}

/**
 * Suche, die vier Kategorien und der Filter-Knopf — gemeinsam für Rezeptliste und Rezeptauswahl
 * (rezepte A15). Tags, Favoriten und Sortierung liegen im Filter-Blatt.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecipeSearchAndFilter(filter: RecipeFilterState, modifier: Modifier = Modifier) {
    val selection by filter.selection.collectAsStateWithLifecycle()
    val overview by filter.tagOverview.collectAsStateWithLifecycle()
    val pinned by filter.pinnedTags.collectAsStateWithLifecycle()
    val quickTags by filter.quickTags.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    var sheet by rememberSaveable { mutableStateOf(SHEET_NONE) }
    val labels = remember(overview) { overview.associate { it.key to it.label } }
    val count = selection.sheetFilterCount

    Column(modifier = modifier) {
        OutlinedTextField(
            value = selection.query,
            onValueChange = filter::setQuery,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            placeholder = { Text(stringResource(R.string.recipes_search_hint)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (selection.query.isNotBlank()) {
                    IconButton(onClick = { filter.setQuery("") }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear_search))
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        )
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(start = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RecipeCategory.entries.forEach { category ->
                    FilterChip(
                        selected = category in selection.categories,
                        onClick = { filter.toggleCategory(category) },
                        label = { Text(stringResource(category.labelRes())) },
                    )
                }
            }
            IconButton(onClick = { sheet = SHEET_FILTER }) {
                BadgedBox(badge = { if (count > 0) Badge { Text(count.toString()) } }) {
                    Icon(
                        Icons.Filled.Tune,
                        contentDescription = if (count > 0) stringResource(R.string.recipes_filter_open_active, count)
                        else stringResource(R.string.recipes_filter_open),
                    )
                }
            }
        }
        if (count > 0) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (selection.favoritesOnly) {
                    ActiveChip(stringResource(R.string.recipes_filter_favorites), onRemove = filter::toggleFavorites)
                }
                selection.tagKeys.forEach { key ->
                    ActiveChip(labels[key] ?: key, onRemove = { filter.toggleTag(key) })
                }
            }
        }
    }

    if (sheet == SHEET_FILTER) {
        ModalBottomSheet(onDismissRequest = { sheet = SHEET_NONE }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FilterChip(
                    selected = selection.favoritesOnly,
                    onClick = filter::toggleFavorites,
                    label = { Text(stringResource(R.string.recipes_filter_favorites)) },
                    leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                Text(stringResource(R.string.recipes_sort), style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortOrder.entries.forEach { order ->
                        FilterChip(
                            selected = order == selection.sort,
                            onClick = { filter.setSort(order) },
                            label = { Text(stringResource(order.labelRes())) },
                        )
                    }
                }
                Text(stringResource(R.string.recipes_filter_tags), style = MaterialTheme.typography.titleSmall)
                if (quickTags.isEmpty()) {
                    Text(
                        stringResource(R.string.recipes_filter_no_tags),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        quickTags.forEach { tag ->
                            FilterChip(
                                selected = tag.key in selection.tagKeys,
                                onClick = { filter.toggleTag(tag.key) },
                                label = { Text(tag.label) },
                            )
                        }
                    }
                }
                if (overview.isNotEmpty()) {
                    TextButton(onClick = { sheet = SHEET_TAGS }) {
                        Text(stringResource(R.string.recipes_filter_all_tags, overview.size))
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = filter::reset) { Text(stringResource(R.string.recipes_filter_reset)) }
                    Button(onClick = { sheet = SHEET_NONE }) { Text(stringResource(R.string.recipes_filter_done)) }
                }
            }
        }
    }

    if (sheet == SHEET_TAGS) {
        var search by rememberSaveable { mutableStateOf("") }
        val shown = remember(overview, search) { overview.filter { it.label.contains(search.trim(), ignoreCase = true) } }
        ModalBottomSheet(onDismissRequest = { sheet = SHEET_NONE }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.recipes_filter_tag_search)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    items(shown, key = { it.key }) { tag ->
                        val isPinned = tag.key in pinned
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { filter.toggleTag(tag.key) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = tag.key in selection.tagKeys, onCheckedChange = null, modifier = Modifier.padding(12.dp))
                            Text(tag.label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            Text(tag.count.toString(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            IconButton(onClick = { filter.setPinned(tag.key, !isPinned) }) {
                                Icon(
                                    imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = stringResource(
                                        if (isPinned) R.string.recipes_filter_unpin else R.string.recipes_filter_pin, tag.label,
                                    ),
                                )
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                    Button(onClick = { sheet = SHEET_FILTER }) { Text(stringResource(R.string.recipes_filter_done)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveChip(label: String, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = {
            Icon(
                Icons.Filled.Close,
                contentDescription = stringResource(R.string.recipes_filter_remove, label),
                modifier = Modifier.size(16.dp),
            )
        },
    )
}

/** „Keine Rezepte für diese Auswahl“ mit „Filter zurücksetzen“. */
@Composable
fun NoMatchingRecipes(onReset: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.recipes_no_matches), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = onReset) { Text(stringResource(R.string.recipes_filter_reset)) }
        }
    }
}
