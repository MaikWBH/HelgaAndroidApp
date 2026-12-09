package com.helga.android.ui

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.helga.android.LaunchActions
import com.helga.android.R
import com.helga.android.launchIntent
import com.helga.android.ui.shopping.VoiceInput
import timber.log.Timber

/** Kürzel beim langen Druck aufs App-Symbol (plattform A9): Eintippen, Sprechen, Wochenplan. */
object AppShortcuts {

    fun publish(context: Context) {
        val shortcuts = buildList {
            add(
                shortcut(
                    context, "add_item", R.string.shortcut_add_item_short, R.string.shortcut_add_item_long,
                    R.drawable.ic_shortcut_add, LaunchActions.ADD_ITEM,
                )
            )
            if (VoiceInput.isAvailable(context)) {
                add(
                    shortcut(
                        context, "voice_item", R.string.shortcut_voice_item_short, R.string.shortcut_voice_item_long,
                        R.drawable.ic_shortcut_mic, LaunchActions.VOICE_ITEM,
                    )
                )
            }
            add(
                shortcut(
                    context, "weekplan", R.string.shortcut_weekplan_short, R.string.shortcut_weekplan_long,
                    R.drawable.ic_shortcut_weekplan, LaunchActions.OPEN_WEEKPLAN,
                )
            )
        }
        // Kürzel sind Beiwerk: ein Fehler beim Veröffentlichen darf den App-Start nicht verhindern.
        runCatching { ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts) }
            .onFailure { Timber.w(it, "App-Kürzel ließen sich nicht veröffentlichen") }
    }

    private fun shortcut(
        context: Context,
        id: String,
        @StringRes shortLabel: Int,
        @StringRes longLabel: Int,
        @DrawableRes icon: Int,
        action: String,
    ): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(context.getString(shortLabel))
            .setLongLabel(context.getString(longLabel))
            .setIcon(IconCompat.createWithResource(context, icon))
            .setIntent(launchIntent(context, action))
            .build()
}
