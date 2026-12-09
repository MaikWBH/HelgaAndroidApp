package com.helga.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.ui.AppShortcuts
import com.helga.android.ui.theme.HelgaTheme
import com.helga.android.ui.theme.ThemeMode
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var preferences: AppPreferences

    // Start-Wunsch aus Teilen, App-Kürzel oder Widget (plattform A10); null = nichts offen.
    private val launchRequest = MutableStateFlow<LaunchRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppShortcuts.publish(this)
        launchRequest.value = intent.toLaunchRequest(restored = savedInstanceState != null)
        setContent {
            val themeModeStr by preferences.themeMode.collectAsState(initial = "system")
            val accentColor by preferences.accentColor.collectAsState(initial = 0)
            val request by launchRequest.collectAsState()
            HelgaTheme(
                themeMode = ThemeMode.fromString(themeModeStr),
                accentColorIndex = accentColor,
            ) {
                HelgaNavGraph(
                    preferences = preferences,
                    launchRequest = request,
                    onLaunchHandled = { launchRequest.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchRequest.value = intent.toLaunchRequest(restored = false)
    }
}
