package com.helga.android.ui.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.helga.android.LaunchActions
import com.helga.android.R
import com.helga.android.data.local.dao.TodayRecipeRow
import com.helga.android.launchIntent
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

/**
 * Heute-Widget: das heutige Rezept aus dem Wochenplan. Liest über Hilt dieselbe Datenbank wie die
 * App ([widgetEntryPoint]); aktuell gehalten vom [WidgetUpdater], beim beendeten Prozess
 * stündlich über `updatePeriodMillis`.
 */
class TodayRecipeWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val today = LocalDate.now()
        val todayRecipe = context.widgetEntryPoint().weekplanDao().observeTodayRecipe(today.toString())
        val initial = todayRecipe.first()
        val dayName = today.dayOfWeek.getDisplayName(JavaTextStyle.FULL, Locale.GERMAN)

        provideContent {
            // Live sammeln: eine laufende Sitzung führt provideGlance bei update() nicht erneut aus.
            val recipe by todayRecipe.collectAsState(initial)
            GlanceTheme {
                WidgetContent(dayName = dayName, recipe = recipe)
            }
        }
    }
}

@Composable
private fun WidgetContent(dayName: String, recipe: TodayRecipeRow?) {
    val context = LocalContext.current
    // Mit Rezept direkt dorthin, sonst in den Wochenplan zum Planen.
    val target = if (recipe != null) {
        launchIntent(context, LaunchActions.OPEN_RECIPE, recipe.id)
    } else {
        launchIntent(context, LaunchActions.OPEN_WEEKPLAN)
    }
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(12.dp)
            .background(GlanceTheme.colors.surface)
            .clickable(actionStartActivity(target)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "🍳",
                style = TextStyle(fontSize = 24.sp),
            )
            Text(
                text = context.getString(R.string.widget_today_title, dayName),
                modifier = GlanceModifier.padding(start = 4.dp),
                style = TextStyle(
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = GlanceTheme.colors.onSurface,
                ),
            )
        }
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = recipe?.name ?: context.getString(R.string.widget_no_recipe),
            style = TextStyle(
                fontSize = if (recipe != null) 16.sp else 14.sp,
                fontWeight = if (recipe != null) FontWeight.Medium else FontWeight.Normal,
                color = if (recipe != null) GlanceTheme.colors.primary
                        else GlanceTheme.colors.onSurfaceVariant,
            ),
        )
    }
}

class TodayRecipeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayRecipeWidget()
}
