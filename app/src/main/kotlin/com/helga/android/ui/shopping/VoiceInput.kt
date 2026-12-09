package com.helga.android.ui.shopping

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.helga.android.R
import timber.log.Timber

/** Spracheingabe über den Erkennungsdienst des Geräts (einkaufsliste A8). */
object VoiceInput {

    /** Braucht den `<queries>`-Eintrag im Manifest, sonst sieht Android 11+ den Dienst nicht. */
    fun isAvailable(context: Context): Boolean {
        val pm = context.packageManager
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        val matches = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return matches.isNotEmpty()
    }

    fun intent(prompt: String): Intent =
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
}

/**
 * Startet den Sprach-Dialog; `null`, wenn das Gerät keine Spracherkennung hat. Der erste nicht
 * leere Treffer geht an [onText]; Abbruch oder leeres Ergebnis bleiben folgenlos.
 */
@Composable
fun rememberVoiceLauncher(onText: (String) -> Unit): (() -> Unit)? {
    val context = LocalContext.current
    val available = remember(context) { VoiceInput.isAvailable(context) }
    val prompt = stringResource(R.string.voice_prompt)
    val currentOnText by rememberUpdatedState(onText)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull { it.isNotBlank() }
            ?.let { currentOnText(it) }
    }
    if (!available) return null
    return remember(launcher, prompt) {
        {
            try {
                launcher.launch(VoiceInput.intent(prompt))
            } catch (e: ActivityNotFoundException) {
                // Dienst seit der Prüfung entfernt oder gesperrt: kein Absturz, nur kein Dialog.
                Timber.w(e, "Spracherkennung ließ sich nicht starten")
            }
        }
    }
}
