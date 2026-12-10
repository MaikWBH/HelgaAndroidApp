package com.helga.android.data.sync

import com.helga.android.data.local.dao.ReceiptLocalFields
import com.helga.android.data.local.dao.RecipeLocalFields
import com.helga.android.data.local.entity.ReceiptEntity
import com.helga.android.data.local.entity.RecipeEntity
import com.helga.android.data.remote.dto.ReceiptDto
import com.helga.android.data.remote.dto.RecipeDto

/**
 * Übernimmt ein Rezept vom Server, ohne gerätelokale Felder zu verlieren (sync A9).
 *
 * - Favorit und Notizen kommen vom Server. Schickt ein alter Server sie nicht (`null`),
 *   bleibt der lokale Wert.
 * - Das lokale Bild ([RecipeEntity.localImageUri]) wartet auf den Upload und bleibt immer.
 * - [unite]: erster Abgleich mit einem Server, der die Felder kennt. Dann gewinnt nicht der
 *   neuere Stand, sondern beide Seiten werden vereint: Favorit, wenn eine Seite ihn gesetzt
 *   hat; Notizen nach [mergeNotes].
 */
internal fun RecipeDto.toEntityKeeping(local: RecipeLocalFields?, unite: Boolean): RecipeEntity {
    val (favorite, notes) = if (unite && local != null) {
        unitedExtras(local)
    } else {
        (isFavorite ?: local?.isFavorite ?: 0) to (personalNotes ?: local?.personalNotes ?: "")
    }
    return toEntity().copy(
        isFavorite = favorite,
        personalNotes = notes,
        localImageUri = local?.localImageUri ?: "",
    )
}

/** Erster Abgleich: Favorit, wenn eine Seite ihn gesetzt hat; Notizen nach [mergeNotes]. */
internal fun RecipeDto.unitedExtras(local: RecipeLocalFields): Pair<Int, String> =
    maxOf(isFavorite ?: 0, local.isFavorite) to mergeNotes(personalNotes.orEmpty(), local.personalNotes)

/**
 * Erster Abgleich (Abschluss-Review C1): Weicht die Vereinigung vom Server ab, muss sie hoch – auch
 * wenn sie erst aus der Antwort auf den Upload entsteht. Der Zeitstempel muss den des Servers
 * schlagen: Bei gleichem Stand übernähmen andere Geräte die Vereinigung nicht.
 */
internal fun RecipeEntity.uploadIfUnitedDiffers(server: RecipeDto, now: Long): RecipeEntity {
    val differs = isFavorite != (server.isFavorite ?: 0) || personalNotes != server.personalNotes.orEmpty()
    return if (deleted == 0 && differs) copy(dirty = 1, updatedAt = maxOf(now, server.updatedAt + 1)) else this
}

/** Bon vom Server übernehmen; Bild und Lesequelle sind gerätelokal und bleiben (sync A9). */
internal fun ReceiptDto.toEntityKeeping(local: ReceiptLocalFields?): ReceiptEntity {
    val entity = toEntity()
    return if (local == null) entity else entity.copy(localImageUri = local.localImageUri, source = local.source)
}

/**
 * Notizen beider Seiten zusammenführen: Ist eine leer, gilt die andere. Sind beide bis auf
 * Leerraum gleich, gilt der Server. Sonst stehen beide untereinander, der Server zuerst.
 */
internal fun mergeNotes(server: String, local: String): String = when {
    local.isBlank() -> server
    server.isBlank() -> local
    server.trim() == local.trim() -> server
    else -> "$server\n\n$local"
}
