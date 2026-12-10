package com.helga.android.ui.widget

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.helga.android.LaunchActions
import com.helga.android.R
import com.helga.android.data.util.quantityLabel
import com.helga.android.launchIntent
import com.helga.android.ui.shopping.VoiceInput
import com.helga.android.wearprotocol.WearItem
import com.helga.android.wearprotocol.WearSnapshot
import kotlinx.coroutines.flow.first

/**
 * Widget „Einkaufsliste“ (plattform A8): offene Artikel der aktiven Liste nach Gang — dieselbe
 * Quelle wie die Uhr ([com.helga.android.data.repository.ActiveListSnapshotSource]). Ein Tipp
 * hakt ab, „+“ und Mikrofon öffnen die Schnelleingabe, die Kopfzeile die Liste.
 */
class ShoppingListWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshots = context.widgetEntryPoint().activeListSnapshots().snapshots()
        val initial = snapshots.first()
        val voiceAvailable = VoiceInput.isAvailable(context)
        provideContent {
            // Eine laufende Sitzung führt provideGlance bei update() nicht erneut aus (Glance 1.1):
            // ohne Live-Sammeln bliebe ein zweiter Haken innerhalb der Sitzung sichtbar stehen.
            val snapshot by snapshots.collectAsState(initial)
            GlanceTheme {
                ShoppingListContent(snapshot = snapshot, voiceAvailable = voiceAvailable)
            }
        }
    }
}

@Composable
private fun ShoppingListContent(snapshot: WearSnapshot?, voiceAvailable: Boolean) {
    val context = LocalContext.current
    val openAisles = snapshot?.aisles.orEmpty()
        .map { aisle -> aisle.name to aisle.items.filterNot { it.checked } }
        .filter { (_, items) -> items.isNotEmpty() }
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(16.dp)
            .padding(start = 12.dp, end = 4.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = snapshot?.listName ?: context.getString(R.string.shopping_title),
                modifier = GlanceModifier
                    .defaultWeight()
                    .padding(vertical = 12.dp)
                    .clickable(actionStartActivity(launchIntent(context, LaunchActions.OPEN_SHOPPING))),
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = GlanceTheme.colors.onSurface,
                ),
                maxLines = 1,
            )
            HeaderButton(R.drawable.ic_shortcut_add, R.string.shortcut_add_item_long, LaunchActions.ADD_ITEM)
            if (voiceAvailable) {
                HeaderButton(R.drawable.ic_shortcut_mic, R.string.voice_add_item, LaunchActions.VOICE_ITEM)
            }
        }
        when {
            snapshot == null -> EmptyState(R.string.widget_shopping_no_list, GlanceModifier.defaultWeight())
            openAisles.isEmpty() -> EmptyState(R.string.widget_shopping_all_done, GlanceModifier.defaultWeight())
            else -> LazyColumn(modifier = GlanceModifier.defaultWeight().fillMaxWidth()) {
                openAisles.forEach { (aisle, items) ->
                    item { AisleHeader(aisle) }
                    items(items) { item -> ItemRow(item) }
                }
            }
        }
    }
}

/** Symbol-Knopf in der Kopfzeile, 48 dp Tippfläche. */
@Composable
private fun HeaderButton(@DrawableRes icon: Int, @StringRes label: Int, action: String) {
    val context = LocalContext.current
    Image(
        provider = ImageProvider(icon),
        contentDescription = context.getString(label),
        colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
        modifier = GlanceModifier
            .size(48.dp)
            .padding(12.dp)
            .clickable(actionStartActivity(launchIntent(context, action))),
    )
}

@Composable
private fun AisleHeader(name: String) {
    Text(
        text = name.ifBlank { LocalContext.current.getString(R.string.shopping_no_aisle) },
        modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp),
        style = TextStyle(
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = GlanceTheme.colors.primary,
        ),
    )
}

@Composable
private fun ItemRow(item: WearItem) {
    CheckBox(
        checked = false,
        onCheckedChange = actionRunCallback<CheckItemAction>(
            actionParametersOf(CheckItemAction.ITEM_ID to item.id)
        ),
        text = quantityLabel(item.name, item.quantity, item.unit),
        style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurface),
        maxLines = 2,
        modifier = GlanceModifier.fillMaxWidth(),
    )
}

@Composable
private fun EmptyState(@StringRes text: Int, modifier: GlanceModifier) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(
            text = LocalContext.current.getString(text),
            style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant),
        )
    }
}

/** Hakt einen Artikel ab; der Sync folgt wie bei jeder Änderung in der App. */
class CheckItemAction : ActionCallback {

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val itemId = parameters[ITEM_ID] ?: return
        val entryPoint = context.widgetEntryPoint()
        if (entryPoint.shoppingRepository().setChecked(itemId, checked = true)) {
            entryPoint.syncScheduler().triggerOneShot()
        }
        ShoppingListWidget().update(context, glanceId)
    }

    companion object {
        val ITEM_ID = ActionParameters.Key<String>("item_id")
    }
}

class ShoppingListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ShoppingListWidget()
}
