package com.helga.android.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.helga.android.R
import com.helga.android.data.remote.dto.ImportedRecipeDto

/** Vorschau eines erkannten Rezepts samt „Speichern“ — gemeinsam für Adress- und Foto-Import. */
@Composable
internal fun ImportPreview(
    recipe: ImportedRecipeDto,
    isSaving: Boolean,
    onSave: () -> Unit,
) {
    HorizontalDivider()
    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.import_url_preview), style = MaterialTheme.typography.titleMedium)

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(recipe.name.ifBlank { "—" }, style = MaterialTheme.typography.titleMedium)

            if (recipe.description.isNotBlank()) {
                Text(
                    recipe.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (recipe.ingredients.isNotEmpty()) {
                    MetaChip(stringResource(R.string.import_url_ingredients, recipe.ingredients.size))
                }
                if (recipe.instructions.isNotEmpty()) {
                    MetaChip(stringResource(R.string.import_url_steps, recipe.instructions.size))
                }
                val total = formatRecipeDuration(recipe.totalTime)
                if (total.isNotBlank()) {
                    MetaChip(total)
                }
            }

            if (recipe.tags.isNotEmpty()) {
                Text(
                    recipe.tags.joinToString(", "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    Button(
        onClick = onSave,
        modifier = Modifier.fillMaxWidth(),
        enabled = recipe.name.isNotBlank() && !isSaving,
    ) {
        if (isSaving) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            Text(stringResource(R.string.recipe_form_save))
        }
    }
}

@Composable
internal fun MetaChip(text: String) {
    Box(
        modifier = Modifier.padding(horizontal = 0.dp),
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
