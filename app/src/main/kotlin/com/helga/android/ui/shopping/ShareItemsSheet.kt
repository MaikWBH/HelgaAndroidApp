package com.helga.android.ui.shopping

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.helga.android.R
import com.helga.android.data.local.entity.ShoppingListEntity
import com.helga.android.data.util.quantityLabel

/**
 * Vorschau für geteilten Text (plattform A10): Jede erkannte Zeile mit Häkchen, angehakt ist,
 * was nach Artikel aussieht. Erst „Hinzufügen“ legt die gewählten Artikel an.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareItemsSheet(
    draft: ShareDraft,
    lists: List<ShoppingListEntity>,
    onToggle: (Int) -> Unit,
    onTarget: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
        ) {
            Text(stringResource(R.string.share_items_title), style = MaterialTheme.typography.titleLarge)
            TargetListRow(draft.targetListId, lists, onTarget)
            LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                itemsIndexed(draft.entries, key = { index, _ -> index }) { index, entry ->
                    val checked = index in draft.selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = checked, role = Role.Checkbox, onValueChange = { onToggle(index) }),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Bedienung über die ganze Zeile (toggleable), die Checkbox zeigt nur den Zustand.
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text(quantityLabel(entry.name, entry.quantity, entry.unit))
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.share_items_cancel)) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = onConfirm, enabled = draft.selected.isNotEmpty() && draft.targetListId != null) {
                    Text(stringResource(R.string.share_items_add, draft.selected.size))
                }
            }
        }
    }
}

/** „Liste: …“; mit Auswahl nur, wenn es mehr als eine Liste gibt. */
@Composable
private fun TargetListRow(targetListId: String?, lists: List<ShoppingListEntity>, onTarget: (String) -> Unit) {
    val label = stringResource(R.string.share_items_target, lists.firstOrNull { it.id == targetListId }?.name.orEmpty())
    if (lists.size <= 1) {
        Text(label, modifier = Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(label)
            Icon(imageVector = Icons.Filled.ExpandMore, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            lists.forEach { list ->
                DropdownMenuItem(
                    text = { Text(list.name) },
                    onClick = {
                        expanded = false
                        onTarget(list.id)
                    },
                )
            }
        }
    }
}
