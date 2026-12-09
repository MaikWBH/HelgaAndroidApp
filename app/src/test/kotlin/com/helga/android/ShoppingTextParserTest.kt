package com.helga.android

import com.helga.android.data.util.ShoppingEntry
import com.helga.android.data.util.ShoppingTextParser
import com.helga.android.data.util.quantityLabel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Freitext-Zerleger für Spracheingabe, geteilten Text und Widget (einkaufsliste A8,
 * plattform A10): eine Chat-Nachricht oder ein gesprochener Satz wird zu Einkaufsartikeln.
 */
class ShoppingTextParserTest {

    private fun parse(t: String) = ShoppingTextParser.parse(t)
    private fun triples(t: String) = parse(t).map { Triple(it.name, it.quantity, it.unit) }
    private fun names(t: String) = parse(t).map { it.name }

    @Test
    fun `chat message with commas and und gives three items`() =
        assertEquals(
            listOf(Triple("Milch", 1.0, ""), Triple("Zwiebeln", 2.0, ""), Triple("Butter", 1.0, "")),
            triples("Milch, 2 Zwiebeln und Butter"),
        )

    @Test
    fun `decimal comma stays inside one entry`() =
        assertEquals(listOf(Triple("Mehl", 1.5, "kg"), Triple("Eier", 2.0, "")), triples("1,5 kg Mehl und 2 Eier"))

    @Test
    fun `spoken number words become quantities`() =
        assertEquals(listOf(Triple("Wasser", 2.0, "l"), Triple("Brot", 1.0, "")), triples("zwei Liter Wasser und ein Brot"))

    @Test
    fun `list markers and emojis are removed`() =
        assertEquals(listOf("Milch", "Brot", "Mehl", "Salz", "Eier"), names("- Milch\n• Brot\n1. Mehl\n☐ Salz\n🥚 Eier"))

    @Test
    fun `greetings and questions start unchecked`() {
        val e = parse("Hallo Schatz, kannst du noch was mitbringen?\nMilch\nDanke!")
        assertEquals(listOf("Hallo Schatz", "kannst du noch was mitbringen", "Milch"), e.map { it.name })
        assertEquals(listOf(false, false, true), e.map { it.likelyItem })
    }

    @Test
    fun `filler words around an item are removed`() = assertEquals(listOf("Milch"), names("noch Milch bitte"))

    @Test
    fun `duplicates are merged`() = assertEquals(listOf("Milch"), names("Milch, milch"))

    @Test
    fun `note in brackets stays in the name`() = assertEquals(listOf("Tomaten (passiert)"), names("Tomaten (passiert)"))

    @Test
    fun `blank text gives no entries`() = assertEquals(emptyList<ShoppingEntry>(), parse("  \n "))

    @Test
    fun `quantity labels read like the list`() {
        assertEquals("Milch", quantityLabel("Milch", 1.0, ""))
        assertEquals("2 Zwiebeln", quantityLabel("Zwiebeln", 2.0, ""))
        assertEquals("1,5 kg Mehl", quantityLabel("Mehl", 1.5, "kg"))
        assertEquals("500 g Hack", quantityLabel("Hack", 500.0, "g"))
    }
}
