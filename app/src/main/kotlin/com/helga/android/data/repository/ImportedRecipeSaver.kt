package com.helga.android.data.repository

import com.helga.android.data.local.entity.IngredientEntity
import com.helga.android.data.local.entity.InstructionEntity
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.local.entity.TagEntity
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.sync.SyncScheduler
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class NewRecipe(
    val recipe: RecipeEntity,
    val ingredients: List<IngredientEntity>,
    val instructions: List<InstructionEntity>,
    val tags: List<TagEntity>,
)

/** Baut aus einem Import die Datensätze; die erste `newId()` ist die Rezept-ID. */
fun ImportedRecipeDto.toNewRecipe(
    now: Long = System.currentTimeMillis(),
    newId: () -> String = { UUID.randomUUID().toString() },
): NewRecipe {
    val id = newId()
    val recipe = RecipeEntity(
        id = id,
        slug = id,
        name = name,
        description = description,
        recipeYield = recipeYield,
        prepTime = prepTime,
        cookTime = cookTime,
        totalTime = totalTime,
        cuisine = cuisine,
        mealSlot = mealSlot.ifBlank { "other" },
        effort = effort,
        proteinType = proteinType,
        seasonFit = seasonFit,
        sourceUrl = sourceUrl,
        localImageUri = "",
        createdAt = now,
    )
    return NewRecipe(
        recipe = recipe,
        ingredients = ingredients.mapIndexed { idx, ing ->
            IngredientEntity(
                id = newId(), recipeId = id, position = idx,
                quantity = ing.quantity, unit = ing.unit, food = ing.food, note = ing.note,
            )
        },
        instructions = instructions.mapIndexed { idx, ins ->
            InstructionEntity(id = newId(), recipeId = id, position = idx + 1, text = ins.text)
        },
        tags = tags.map { TagEntity(id = newId(), recipeId = id, name = it) },
    )
}

/** `true`, wenn eines der fünf Einordnungsfelder leer ist (`mealSlot` auch bei `"other"`). */
fun ImportedRecipeDto.needsClassification(): Boolean =
    mealSlot.isBlank() || mealSlot == "other" || proteinType.isBlank() ||
        effort.isBlank() || cuisine.isBlank() || seasonFit.isBlank()

/** Gemeinsamer Speicherweg von URL- und Foto-Import (rezepte A14). */
@Singleton
class ImportedRecipeSaver @Inject constructor(
    private val repository: RecipeRepository,
    private val classifier: RecipeClassifier,
    private val syncScheduler: SyncScheduler,
) {
    suspend fun save(dto: ImportedRecipeDto): String {
        val new = dto.toNewRecipe()
        repository.saveRecipe(new.recipe, new.ingredients, new.instructions, new.tags)
        syncScheduler.triggerOneShot()
        if (dto.needsClassification()) {
            classifier.classifyInBackground(new.recipe, new.ingredients.map { it.food }, new.tags.map { it.name })
        }
        return new.recipe.id
    }
}
