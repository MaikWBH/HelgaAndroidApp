package com.helga.android.data.repository

import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.model.recipeCategoryOf
import com.helga.android.data.remote.SyncApiFactory
import com.helga.android.data.remote.dto.AiClassifyRequest
import com.helga.android.data.remote.dto.AiClassifyResponse
import com.helga.android.data.sync.SyncScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Füllt **leere** Einordnungsfelder aus der KI-Antwort; von Hand gesetzte Werte bleiben.
 * `mealSlot` gilt bei `""` und `"other"` als leer; ein leeres Ergebnisfeld (bei `mealSlot` auch
 * `"other"`) ändert nichts.
 */
fun RecipeEntity.withClassification(result: AiClassifyResponse): RecipeEntity = copy(
    mealSlot = if (mealSlot.isBlank() || mealSlot == "other") {
        result.mealSlot.takeUnless { it.isBlank() || it == "other" } ?: mealSlot
    } else mealSlot,
    proteinType = if (recipeCategoryOf(proteinType) == null) result.proteinType.ifBlank { proteinType } else proteinType,
    effort = effort.ifBlank { result.effort },
    cuisine = cuisine.ifBlank { result.cuisine },
    seasonFit = seasonFit.ifBlank { result.seasonFit },
)

/**
 * Speichern aus dem Formular: Hat die Einordnung das Rezept geändert, während das Formular offen war,
 * und das Formular das Feld nicht angefasst (gleich dem geladenen Wert), bleibt der neuere Wert.
 */
fun RecipeEntity.keepingLateClassification(loaded: RecipeEntity, current: RecipeEntity): RecipeEntity = copy(
    mealSlot = if (mealSlot == loaded.mealSlot) current.mealSlot else mealSlot,
    proteinType = if (proteinType == loaded.proteinType.trim()) current.proteinType else proteinType,
    effort = if (effort == loaded.effort.trim()) current.effort else effort,
    cuisine = if (cuisine == loaded.cuisine.trim()) current.cuisine else cuisine,
    seasonFit = if (seasonFit == loaded.seasonFit.trim()) current.seasonFit else seasonFit,
)

/**
 * Ordnet ein neues Rezept in einem eigenen Coroutine-Bereich ein — die Einordnung überlebt das
 * Schließen des Bildschirms (rezepte A14). Fehler bleiben still: Das Rezept ist schon gespeichert.
 */
@Singleton
class RecipeClassifier internal constructor(
    private val apiFactory: SyncApiFactory,
    private val repository: RecipeRepository,
    private val syncScheduler: SyncScheduler,
    private val scope: CoroutineScope,
) {
    @Inject
    constructor(
        apiFactory: SyncApiFactory,
        repository: RecipeRepository,
        syncScheduler: SyncScheduler,
    ) : this(apiFactory, repository, syncScheduler, CoroutineScope(SupervisorJob() + Dispatchers.IO))

    fun classifyInBackground(recipe: RecipeEntity, ingredients: List<String>, tags: List<String>) {
        scope.launch {
            try {
                val result = apiFactory.api().classifyRecipe(
                    AiClassifyRequest(recipe.name, recipe.description, tags, ingredients)
                )
                // Nach der Antwort neu lesen: Zwischenzeitliche Änderungen am Rezept bleiben.
                val current = repository.findById(recipe.id) ?: return@launch
                val merged = current.withClassification(result)
                if (merged != current) {
                    repository.upsertLocal(merged)
                    syncScheduler.triggerOneShot()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // still: Rezept ist bereits gespeichert
            }
        }
    }
}
