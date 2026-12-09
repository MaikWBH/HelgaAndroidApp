package com.helga.android

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Gemeinsamer Startweg (plattform A10): Teilen, App-Kürzel und Widgets werden zu einem
 * [LaunchRequest]. `Intent.ACTION_SEND` und die Flags sind Konstanten und laufen im JVM-Test.
 */
class LaunchRequestTest {

    private fun share(text: String, flags: Int = 0, restored: Boolean = false) =
        launchRequestOf(Intent.ACTION_SEND, "text/plain", text, null, flags, restored)

    private fun action(action: String, recipeId: String? = null) =
        launchRequestOf(action, null, null, recipeId, 0, false)

    @Test
    fun `url at the start imports the recipe`() =
        assertEquals(
            LaunchRequest.ImportRecipe("https://www.chefkoch.de/rezepte/1/a.html"),
            share("https://www.chefkoch.de/rezepte/1/a.html"),
        )

    @Test
    fun `url inside a chat message imports the recipe`() =
        assertEquals(
            LaunchRequest.ImportRecipe("https://www.chefkoch.de/rezepte/123/Gulasch.html"),
            share("Schau mal: https://www.chefkoch.de/rezepte/123/Gulasch.html."),
        )

    @Test
    fun `text without url becomes shared text`() =
        assertEquals(LaunchRequest.SharedText("Milch, 2 Zwiebeln und Butter"), share("Milch, 2 Zwiebeln und Butter"))

    @Test
    fun `shortcut and widget actions map to their requests`() {
        assertEquals(LaunchRequest.AddItem, action(LaunchActions.ADD_ITEM))
        assertEquals(LaunchRequest.VoiceItem, action(LaunchActions.VOICE_ITEM))
        assertEquals(LaunchRequest.OpenShopping, action(LaunchActions.OPEN_SHOPPING))
        assertEquals(LaunchRequest.OpenWeekplan, action(LaunchActions.OPEN_WEEKPLAN))
    }

    @Test
    fun `open recipe needs an id`() {
        assertNull(action(LaunchActions.OPEN_RECIPE, recipeId = null))
        assertEquals(LaunchRequest.OpenRecipe("r1"), action(LaunchActions.OPEN_RECIPE, recipeId = "r1"))
    }

    @Test
    fun `restored activity does not repeat the launch request`() = assertNull(share("Milch", restored = true))

    @Test
    fun `reopening from recent apps does not repeat the launch request`() =
        assertNull(share("Milch", flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))

    @Test
    fun `blank shares and unknown actions are ignored`() {
        assertNull(share(""))
        assertNull(action(Intent.ACTION_MAIN))
    }
}
