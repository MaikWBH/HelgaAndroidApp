package com.helga.android.wear

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Checkbox
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import androidx.wear.compose.material.dialog.Alert
import androidx.wear.compose.material.dialog.Dialog
import com.helga.android.wearprotocol.WearItem

/**
 * Einkaufsliste auf der Uhr. Lünette/Krone scrollt automatisch: `ScalingLazyColumn` bringt ab
 * wear-compose 1.4 Rotary-Unterstützung mit (Standardwert von `rotaryScrollableBehavior`).
 */
@Composable
fun WearShoppingScreen(
    state: WearUiState,
    onToggleItem: (WearItem) -> Boolean,
    onToggleAisle: (String) -> Unit,
    onToggleAll: () -> Unit,
    onDeleteChecked: () -> Unit,
) {
    val listState = rememberScalingLazyListState()
    val haptics = LocalHapticFeedback.current
    var confirmDelete by remember { mutableStateOf(false) }

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) },
    ) {
        ScalingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title") {
                ListHeader {
                    Text(
                        text = state.listName ?: stringResource(R.string.app_name),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            when {
                !state.loaded -> item(key = "loading") { InfoText(stringResource(R.string.wear_loading)) }
                state.listName == null -> item(key = "empty") {
                    InfoText(
                        stringResource(if (state.phoneConnected) R.string.wear_no_list else R.string.wear_no_phone)
                    )
                }
                else -> {
                    if (!state.phoneConnected) {
                        item(key = "offline") { InfoText(stringResource(R.string.wear_offline)) }
                    }
                    item(key = "actions") {
                        ActionRow(
                            deleteEnabled = state.checkedCount > 0,
                            anyExpanded = state.anyExpanded,
                            onDeleteClick = { confirmDelete = true },
                            onToggleAll = onToggleAll,
                        )
                    }
                    if (state.aisles.isEmpty()) {
                        item(key = "no_items") { InfoText(stringResource(R.string.wear_no_items)) }
                    }
                    state.aisles.forEach { aisle ->
                        item(key = "aisle_${aisle.name}") {
                            AisleChip(aisle = aisle, onClick = { onToggleAisle(aisle.name) })
                        }
                        if (aisle.expanded) {
                            items(aisle.items, key = { it.id }) { item ->
                                ItemChip(
                                    item = item,
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val aisleDone = onToggleItem(item)
                                        if (aisleDone) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    Dialog(showDialog = confirmDelete, onDismissRequest = { confirmDelete = false }) {
        Alert(
            title = {
                Text(
                    text = pluralStringResource(R.plurals.wear_delete_confirm, state.checkedCount, state.checkedCount),
                    textAlign = TextAlign.Center,
                )
            },
            negativeButton = {
                Button(
                    onClick = { confirmDelete = false },
                    colors = ButtonDefaults.secondaryButtonColors(),
                ) {
                    Icon(Icons.Default.Close, contentDescription = stringResource(R.string.wear_cancel))
                }
            },
            positiveButton = {
                Button(
                    onClick = {
                        confirmDelete = false
                        onDeleteChecked()
                    },
                ) {
                    Icon(Icons.Default.Check, contentDescription = stringResource(R.string.wear_confirm_delete))
                }
            },
        )
    }
}

@Composable
private fun InfoText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.caption1,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ActionRow(
    deleteEnabled: Boolean,
    anyExpanded: Boolean,
    onDeleteClick: () -> Unit,
    onToggleAll: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Button(
            onClick = onDeleteClick,
            enabled = deleteEnabled,
            colors = ButtonDefaults.secondaryButtonColors(),
            modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
        ) {
            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.wear_delete_checked))
        }
        Button(
            onClick = onToggleAll,
            colors = ButtonDefaults.secondaryButtonColors(),
            modifier = Modifier.size(ButtonDefaults.SmallButtonSize),
        ) {
            Icon(
                imageVector = if (anyExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(if (anyExpanded) R.string.wear_collapse_all else R.string.wear_expand_all),
            )
        }
    }
}

@Composable
private fun AisleChip(aisle: AisleUi, onClick: () -> Unit) {
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (aisle.done) ChipDefaults.secondaryChipColors() else ChipDefaults.primaryChipColors(),
        label = {
            Text(
                text = aisle.name.ifBlank { stringResource(R.string.wear_aisle_none) },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        secondaryLabel = {
            Text(
                text = if (aisle.done) stringResource(R.string.wear_aisle_done)
                else stringResource(R.string.wear_open_items, aisle.openCount),
            )
        },
        icon = {
            Icon(
                imageVector = when {
                    aisle.done -> Icons.Default.Check
                    aisle.expanded -> Icons.Default.KeyboardArrowUp
                    else -> Icons.Default.KeyboardArrowDown
                },
                contentDescription = null, // Zustand steht im Text daneben
            )
        },
    )
}

@Composable
private fun ItemChip(item: WearItem, onClick: () -> Unit) {
    val quantity = formatQuantity(item.quantity, item.unit)
    Chip(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = if (item.checked) ChipDefaults.childChipColors() else ChipDefaults.secondaryChipColors(),
        label = {
            Text(
                text = item.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
            )
        },
        secondaryLabel = quantity?.let { { Text(text = it) } },
        icon = { Checkbox(checked = item.checked) },
    )
}
