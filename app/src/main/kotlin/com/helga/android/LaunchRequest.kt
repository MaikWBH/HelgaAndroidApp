package com.helga.android

import android.content.Context
import android.content.Intent

/**
 * Was die App beim Start oder bei einem neuen Intent tun soll – gemeinsamer Startweg für
 * Teilen, App-Kürzel und Widgets (plattform A10).
 */
sealed interface LaunchRequest {
    data class ImportRecipe(val url: String) : LaunchRequest
    data class SharedText(val text: String) : LaunchRequest
    data object AddItem : LaunchRequest
    data object VoiceItem : LaunchRequest
    data object OpenShopping : LaunchRequest
    data object OpenWeekplan : LaunchRequest
    data class OpenRecipe(val recipeId: String) : LaunchRequest
}

/** Eigene Intent-Aktionen; fest, damit sie nicht vom Paketnamen abhängen. */
object LaunchActions {
    const val ADD_ITEM = "com.helga.android.action.ADD_ITEM"
    const val VOICE_ITEM = "com.helga.android.action.VOICE_ITEM"
    const val OPEN_SHOPPING = "com.helga.android.action.OPEN_SHOPPING"
    const val OPEN_WEEKPLAN = "com.helga.android.action.OPEN_WEEKPLAN"
    const val OPEN_RECIPE = "com.helga.android.action.OPEN_RECIPE"
    const val EXTRA_RECIPE_ID = "recipe_id"
}

private val URL_RE = Regex("""https?://\S+""")
private const val URL_TRAILING_CHARS = ".,)!?\"'“”"

/** Erste Adresse im Text, ohne Satzzeichen am Ende („…Gulasch.html.“ → „…Gulasch.html“). */
fun firstUrl(text: String): String? =
    URL_RE.find(text)?.value?.trimEnd { it in URL_TRAILING_CHARS }

/**
 * `null`, wenn nichts zu tun ist. Eine nach Drehung oder Prozess-Tod neu aufgebaute Activity
 * ([restored]) und das Öffnen aus „Zuletzt verwendet“ (Android liefert dann den alten Intent noch
 * einmal) lösen nichts erneut aus.
 */
fun launchRequestOf(
    action: String?,
    mimeType: String?,
    text: String?,
    recipeId: String?,
    flags: Int,
    restored: Boolean,
): LaunchRequest? {
    if (restored || flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    return when (action) {
        Intent.ACTION_SEND -> when {
            mimeType?.startsWith("text/") != true || text.isNullOrBlank() -> null
            else -> firstUrl(text)?.let { LaunchRequest.ImportRecipe(it) } ?: LaunchRequest.SharedText(text)
        }
        LaunchActions.ADD_ITEM -> LaunchRequest.AddItem
        LaunchActions.VOICE_ITEM -> LaunchRequest.VoiceItem
        LaunchActions.OPEN_SHOPPING -> LaunchRequest.OpenShopping
        LaunchActions.OPEN_WEEKPLAN -> LaunchRequest.OpenWeekplan
        LaunchActions.OPEN_RECIPE -> recipeId?.takeIf { it.isNotBlank() }?.let { LaunchRequest.OpenRecipe(it) }
        else -> null
    }
}

fun Intent.toLaunchRequest(restored: Boolean): LaunchRequest? = launchRequestOf(
    action = action,
    mimeType = type,
    text = getStringExtra(Intent.EXTRA_TEXT),
    recipeId = getStringExtra(LaunchActions.EXTRA_RECIPE_ID),
    flags = flags,
    restored = restored,
)

/**
 * Intent für App-Kürzel und Widgets. Eine schon offene App bekommt ihn per `onNewIntent`
 * statt einer zweiten Instanz.
 */
fun launchIntent(context: Context, action: String, recipeId: String? = null): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(action)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .apply { if (recipeId != null) putExtra(LaunchActions.EXTRA_RECIPE_ID, recipeId) }
