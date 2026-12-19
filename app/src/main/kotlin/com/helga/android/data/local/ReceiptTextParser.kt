package com.helga.android.data.local

/** Eine erkannte Bon-Position vor dem Speichern. */
data class ParsedReceiptLine(
    val name: String,
    val rawText: String,
    val quantity: Double,
    val unitPrice: Double,
    val totalPrice: Double,
)

/**
 * Liest Positionen aus den Textzeilen eines Bons (On-Device-OCR), ohne Android-Typen.
 *
 * - Nur der Bereich **vor** der Summenzeile („SUMME“, „zu zahlen“, „Total“) enthält Artikel; Zahlung,
 *   Steuertabelle und Kartenbeleg danach werden nie zu Positionen.
 * - Name und Preis dürfen auf getrennten Zeilen stehen (schräges Foto: ML Kit trennt die Spalten), auch
 *   mit dem Preis zuerst. Ein Preis gehört zum zuletzt gelesenen Namen; ältere Namen ohne Preis sind
 *   Kopfzeilen und verfallen.
 * - Mengenzeilen („2 Stk x 2,29“, „0,564 kg x 1,99 EUR/kg“) ergänzen die Position davor, statt eine
 *   eigene zu bilden.
 */
object ReceiptTextParser {

    fun parseItems(rows: List<String>): List<ParsedReceiptLine> {
        val items = mutableListOf<ParsedReceiptLine>()
        val pendingPrices = ArrayDeque<Pair<String, Double>>()
        var pendingName: String? = null
        var pendingQuantity: Double? = null

        fun add(name: String, raw: String, price: Double) {
            items += ParsedReceiptLine(name.trim(), raw.trim(), 1.0, price, price)
        }

        fun applyQuantity(quantity: Double, unitPrice: Double) {
            val last = items.lastOrNull() ?: return
            items[items.lastIndex] = last.copy(quantity = quantity, unitPrice = unitPrice)
        }

        for (raw in rows) {
            val row = raw.trim()
            if (row.isEmpty()) continue
            if (isTotalLine(row)) break
            if (CURRENCY_HEADER.matches(row)) { pendingName = null; continue }
            if (isMetadataLine(row)) continue

            val quantityLine = QUANTITY_LINE.find(row)
            if (quantityLine != null) {
                val quantity = quantityLine.groupValues[1].toAmount()
                val unit = quantityLine.groupValues[2].toAmount()
                if (quantity != null && unit != null) applyQuantity(quantity, unit)
                pendingQuantity = null
                continue
            }
            val quantityHead = QUANTITY_HEAD.find(row)
            if (quantityHead != null) {
                pendingQuantity = quantityHead.groupValues[1].toAmount()
                continue
            }

            val priceOnly = PRICE_ONLY.find(row)?.groupValues?.get(1)?.toAmount()
            if (priceOnly != null) {
                val quantity = pendingQuantity
                val name = pendingName
                when {
                    quantity != null -> { applyQuantity(quantity, priceOnly); pendingQuantity = null }
                    name != null -> { add(name, "$name $row", priceOnly); pendingName = null }
                    else -> pendingPrices.addLast(row to priceOnly)
                }
                continue
            }

            val direct = ITEM_PRICE.find(row)
            val directName = direct?.let { row.substring(0, it.range.first).trim() }
            val directPrice = direct?.groupValues?.get(1)?.toAmount()
            if (directName != null && directPrice != null && directName.any { it.isLetter() }) {
                add(directName, row, directPrice)
                pendingName = null
                continue
            }

            if (row.count { it.isLetter() } >= 2 && !DECORATED.containsMatchIn(row)) {
                val waiting = pendingPrices.removeFirstOrNull()
                if (waiting != null) add(row, "$row ${waiting.first}", waiting.second)
                else pendingName = row
            }
        }
        return items
    }

    /** Zahlungs-, Steuer- und Kopfzeilen; Wortgrenzen, damit „Rhabarber“ (bar) ein Artikel bleibt. */
    fun isMetadataLine(line: String): Boolean {
        val lower = line.lowercase()
        return TAX_ROW.containsMatchIn(lower) || METADATA_REGEXES.any { it.containsMatchIn(lower) }
    }

    private fun isTotalLine(line: String): Boolean = TOTAL_LINE.containsMatchIn(line.lowercase())

    private fun String.toAmount(): Double? = replace(",", ".").toDoubleOrNull()

    private const val PRICE = """(-?\d+[.,]\d{2})"""
    private const val SUFFIX = """\s*(?:[A-Za-z]|€|EUR)?\s*$"""
    private val ITEM_PRICE = Regex(PRICE + SUFFIX)
    private val PRICE_ONLY = Regex("""^\s*""" + PRICE + SUFFIX)
    private val QUANTITY_LINE =
        Regex("""^\s*(\d+(?:[.,]\d+)?)\s*(?:stk|st|kg|g)?\.?\s*[x×*]\s*(\d+[.,]\d{2})""", RegexOption.IGNORE_CASE)
    private val QUANTITY_HEAD =
        Regex("""^\s*(\d+(?:[.,]\d+)?)\s*(?:stk|st|kg|g)?\.?\s*[x×*]\s*$""", RegexOption.IGNORE_CASE)
    private val CURRENCY_HEADER = Regex("""^\s*(?:eur|euro|€)\s*$""", RegexOption.IGNORE_CASE)
    private val DECORATED = Regex("""^\s*\*""")
    private val TOTAL_LINE = Regex("""\bsumme\b|\bzu zahlen\b|\btotal\b|\bzahlbetrag\b""")

    // Steuertabelle: „A= 19,0% …“, „B: 7% …“
    private val TAX_ROW = Regex("""^\s*[a-d]\s*[=:]""")

    private val METADATA_REGEXES: List<Regex> = listOf(
        "summe", "zwischensumme", "total", "zahlen", "zahlbetrag",
        "betrag", "mwst", "steuer", "ust",
        "netto", "brutto", "rückgeld", "ruckgeld", "gegeben", "rückgabe",
        "kartenzahlung", "karte", "bar", "kasse", "kassierer", "bon", "beleg",
        "rechnung", "datum", "uhrzeit", "zeit", "danke", "wiedersehen",
        "rabatt", "geg", "visa", "mastercard", "maestro", "girocard", "kundenbeleg", "approved",
        "tse", "terminal", "trace", "uid", "nr",
    ).map { Regex("""\b""" + Regex.escape(it) + """\b""") } +
        // Wortanfänge: „Gesamtbetrag“, „Gesamtsumme“
        listOf(Regex("""\bgesamt"""))
}
