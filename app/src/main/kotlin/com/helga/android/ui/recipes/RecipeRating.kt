package com.helga.android.ui.recipes

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.helga.android.R

/**
 * Tipp-Regel der Sterne (rezepte A11, Frage 12): Ein Tipp auf den bereits gesetzten Stern
 * nimmt die Bewertung zurück (0 = unbewertet), jeder andere Stern ersetzt sie.
 */
fun nextRating(current: Int, tapped: Int): Int = if (tapped == current) 0 else tapped

/**
 * Fünf antippbare Sterne (rezepte A11), gemeinsam für Rezeptdetail und „Wie war's?".
 * Die Tipp-Regel gehört dem Aufrufer: [onRate] bekommt den angetippten Stern (1–5).
 */
@Composable
fun StarRatingRow(
    rating: Int,
    onRate: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..5) {
            IconButton(
                onClick = { onRate(i) },
                modifier = Modifier.semantics { selected = i == rating },
            ) {
                Icon(
                    imageVector = if (i <= rating) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = pluralStringResource(R.plurals.recipe_rating_stars, i, i),
                    tint = if (i <= rating) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
            }
        }
    }
}
