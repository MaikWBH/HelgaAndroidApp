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
    val favorite = if (unite && local != null) {
        maxOf(isFavorite ?: 0, local.isFavorite)
    } else {
        isFavorite ?: local?.isFavorite ?: 0
    }
    val notes = if (unite && local != null) {
        mergeNotes(personalNotes.orEmpty(), local.personalNotes)
    } else {
        personalNotes ?: local?.personalNotes ?: ""
    }
    return toEntity().copy(
        isFavorite = favorite,
        personalNotes = notes,
        localImageUri = local?.localImageUri ?: "",
    )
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
