package com.helga.android

import com.helga.android.data.local.dao.ReceiptLocalFields
import com.helga.android.data.local.dao.RecipeLocalFields
import com.helga.android.data.remote.dto.ReceiptDto
import com.helga.android.data.remote.dto.RecipeDto
import com.helga.android.data.sync.mergeNotes
import com.helga.android.data.sync.toEntityKeeping
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * sync A9: Ein Server-Gewinner darf die gerätelokalen Felder nicht überschreiben. Favorit und
 * Notizen kommen vom Server, sobald er sie kennt; vorher (alter Server schickt `null`) bleibt der
 * lokale Wert. Das lokale Bild wartet immer auf den Upload. Beim ersten Abgleich mit einem Server,
 * der die Felder kennt, werden beide Seiten zusammengeführt.
 */
class LocalFieldMergeTest {

    private val local = RecipeLocalFields("r1", isFavorite = 1, personalNotes = "lokal", localImageUri = "/files/images/a.jpg")

    @Test
    fun `server values win after the first merge`() {
        val e = RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0, personalNotes = "").toEntityKeeping(local, unite = false)
        assertEquals(0, e.isFavorite)
        assertEquals("", e.personalNotes)
    }

    @Test
    fun `fields missing from an old server keep the local values`() {
        val e = RecipeDto(id = "r1", updatedAt = 200L).toEntityKeeping(local, unite = false)
        assertEquals(1, e.isFavorite)
        assertEquals("lokal", e.personalNotes)
    }

    @Test
    fun `a pending local image always survives`() =
        assertEquals(
            "/files/images/a.jpg",
            RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0).toEntityKeeping(local, unite = false).localImageUri,
        )

    @Test
    fun `first merge unites favorites`() {
        assertEquals(1, RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 0).toEntityKeeping(local, unite = true).isFavorite)
        assertEquals(1, RecipeDto(id = "r1", updatedAt = 200L, isFavorite = 1).toEntityKeeping(local.copy(isFavorite = 0), unite = true).isFavorite)
    }

    @Test
    fun `first merge joins different notes and keeps equal notes once`() {
        assertEquals("A\n\nB", mergeNotes("A", "B"))
        assertEquals("A", mergeNotes("A", ""))
        assertEquals("B", mergeNotes("", "B"))
        assertEquals("A", mergeNotes("A", " A "))
    }

    @Test
    fun `unknown local row falls back to server values and defaults`() {
        val e = RecipeDto(id = "r9", updatedAt = 200L, isFavorite = 1, personalNotes = "S").toEntityKeeping(null, unite = true)
        assertEquals(1, e.isFavorite)
        assertEquals("S", e.personalNotes)
        assertEquals("", e.localImageUri)
    }

    @Test
    fun `receipt keeps its local image and source`() {
        val e = ReceiptDto(id = "b1", updatedAt = 200L).toEntityKeeping(ReceiptLocalFields("b1", "/files/receipts/b1.jpg", "ai"))
        assertEquals("/files/receipts/b1.jpg", e.localImageUri)
        assertEquals("ai", e.source)
    }
}
