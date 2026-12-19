package com.helga.android

import com.helga.android.data.local.ReceiptTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** On-Device-Bonleser: Zeilen eines echten REWE-Bons (28.11.2026), so wie ML Kit sie liefert. */
class ReceiptTextParserTest {

    private val header = listOf(
        "REWE", "REWE", "** Leiberger Str.10 **", "*** 33181 Bad Wünnenberg ***", "UID Nr.: DE195570751", "EUR",
    )

    private val footer = listOf(
        "SUMME EUR 55,25",
        "Geg. VISA EUR 55,25",
        "* * Kundenbeleg * *",
        "Datum: 28.11.2026",
        "Betrag EUR 55,25",
        "Steuer % Netto Steuer Brutto",
        "A= 19,0% 9,82 1,86 11,68",
        "B= 7,0% 40,72 2,85 43,57",
        "Gesamtbetrag 50,54 4,71 55,25",
    )

    private val expectedNames = listOf(
        "BANANE BIO", "GEMUESEMAULTASCH", "NOT MLK 3,5%", "MONTE SCHOKO", "BACKFISCHSTAEB.",
        "AIRFRYER POMMES", "DIJON-SENF ORIG.", "MAYONNAISE", "ERBSEN KAROTTEN", "MAIS 370ML",
        "SNACK NUSSE", "KINDER UE-EI", "EPIC FRESH", "NIVEA DEO INV.",
    )

    @Test fun `rows with name and price give every item and nothing after the total`() {
        val rows = header + listOf(
            "BANANE BIO 1,12 B",
            "0,564 kg x 1,99 EUR/kg",
            "GEMUESEMAULTASCH 4,58 B",
            "2 Stk x 2,29",
            "NOT MLK 3,5% 4,98 A",
            "2 Stk x 2,49",
            "MONTE SCHOKO 2,49 B",
            "BACKFISCHSTAEB. 17,37 B",
            "3 Stk x 5,79",
            "AIRFRYER POMMES 3,58 B",
            "2 Stk x 1,79",
            "DIJON-SENF ORIG. 2,79 B",
            "MAYONNAISE 2,79 B",
            "ERBSEN KAROTTEN 1,49 B",
            "MAIS 370ML 1,09 B",
            "SNACK NUSSE 3,89 B",
            "KINDER UE-EI 2,38 B",
            "2 Stk x 1,19",
            "EPIC FRESH 3,75 A",
            "NIVEA DEO INV. 2,95 A",
        ) + footer

        val items = ReceiptTextParser.parseItems(rows)

        assertEquals(expectedNames, items.map { it.name })
        assertEquals(55.25, items.sumOf { it.totalPrice }, 0.001)
        val maultaschen = items[1]
        assertEquals(listOf(2.0, 2.29, 4.58), listOf(maultaschen.quantity, maultaschen.unitPrice, maultaschen.totalPrice))
        val banane = items[0]
        assertEquals(listOf(0.564, 1.99, 1.12), listOf(banane.quantity, banane.unitPrice, banane.totalPrice))
    }

    @Test fun `name and price on separate rows are paired`() {
        // Schräg fotografiert: ML Kit legt Namen und Preise in getrennte Zeilen, mal Preis zuerst.
        val rows = header + listOf(
            "BANANE BIO", "1,12 B", "0,564 kg x 1,99 EUR/kg",
            "4,58 B", "GEMUESEMAULTASCH", "2 Stk x 2,29",
            "NOT MLK 3,5%", "4,98 A",
            "MONTE SCHOKO", "2,49 B",
        ) + footer

        val items = ReceiptTextParser.parseItems(rows)

        assertEquals(listOf("BANANE BIO", "GEMUESEMAULTASCH", "NOT MLK 3,5%", "MONTE SCHOKO"), items.map { it.name })
        assertEquals(listOf(1.12, 4.58, 4.98, 2.49), items.map { it.totalPrice })
        assertEquals(2.0, items[1].quantity, 0.0)
    }

    @Test fun `payment, tax and total lines are never items`() {
        val items = ReceiptTextParser.parseItems(header + listOf("MAYONNAISE 2,79 B") + footer)
        assertEquals(listOf("MAYONNAISE"), items.map { it.name })
    }

    @Test fun `receipt without a total line still drops payment and tax rows`() {
        val rows = listOf("MAYONNAISE 2,79 B", "Geg. VISA EUR 55,25", "A= 19,0% 9,82 1,86 11,68", "Gesamtbetrag 50,54 4,71 55,25")
        assertEquals(listOf("MAYONNAISE"), ReceiptTextParser.parseItems(rows).map { it.name })
    }

    @Test fun `header lines are not paired with the first price`() {
        val rows = listOf("REWE", "UID Nr.: DE195570751", "EUR", "1,12 B", "BANANE BIO", "SUMME EUR 1,12")
        val items = ReceiptTextParser.parseItems(rows)
        assertEquals(listOf("BANANE BIO"), items.map { it.name })
        assertTrue(items.all { it.totalPrice == 1.12 })
    }
}
