package com.helga.android

import com.helga.android.ui.recipes.nextRating
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tipp-Regel der Sterne im Rezeptdetail (rezepte A11, Frage 12). */
class RecipeRatingTest {

    @Test
    fun `tapping another star replaces the rating`() {
        assertEquals(3, nextRating(current = 0, tapped = 3))
        assertEquals(2, nextRating(current = 4, tapped = 2))
        assertEquals(5, nextRating(current = 1, tapped = 5))
    }

    @Test
    fun `tapping the set star clears the rating`() {
        assertEquals(0, nextRating(current = 4, tapped = 4))
        assertEquals(0, nextRating(current = 1, tapped = 1))
    }
}
