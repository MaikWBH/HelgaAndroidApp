package com.helga.android.data.util

/**
 * Ein Artikel aus Freitext. [likelyItem] = `false` für Teile, die eher Gruß, Frage oder Satz
 * sind; die Teilen-Vorschau zeigt sie ohne Häkchen.
 */
data class ShoppingEntry(val name: String, val quantity: Double, val unit: String, val likelyItem: Boolean)

/**
 * Zerlegt Freitext in Einkaufsartikel – gemeinsam für Spracheingabe, geteilten Text und Widget
 * (einkaufsliste A8, plattform A10). „Milch, 2 Zwiebeln und Butter“ → drei Artikel;
 * „1,5 kg Mehl“ bleibt einer. Menge und Einheit erkennt [IngredientLineParser].
 */
object ShoppingTextParser {

    // 1. Zeilenumbruch, „;“, Komma (außer zwischen zwei Ziffern), „und“, „sowie“, „&“, „+“.
    private val SEPARATOR = Regex("""(?i)\r?\n|;|(?<!\d),|,(?!\d)|\s+(?:und|sowie|&|\+)\s+""")
    private val WHITESPACE = Regex("""\s+""")
    private val GREETINGS = setOf(
        "hallo", "hi", "hey", "moin", "servus", "liebe", "lieber", "danke", "gruß", "grüße", "lg",
    )

    // 3. Aufzählungszeichen und Satzzeichen am Ende.
    private val NUMBERED_MARKER = Regex("""^\d+[.)]\s+""")
    private val LEADING_SYMBOLS = Regex("""^[^\p{L}\p{N}]+""")
    private val TRAILING_PUNCTUATION = Regex("""[.?!:]+$""")

    // 4. Füllwörter als ganze Wörter: vorne beliebig oft, hinten „bitte“/„danke“.
    private val LEADING_FILLERS = Regex("""(?i)^(?:(?:bitte|noch|auch)(?:\s+|$))+""")
    private val TRAILING_FILLERS = Regex("""(?i)(?:(?:^|\s+)(?:bitte|danke))+$""")

    // 5. Führendes Zahlwort.
    private val FIRST_WORD = Regex("""^(\S+)\s+(.+)$""")
    private val NUMBER_WORDS: Map<String, String> = buildMap {
        listOf("ein", "eine", "einen", "einem", "einer").forEach { put(it, "1") }
        listOf("zwei", "drei", "vier", "fünf", "sechs", "sieben", "acht", "neun", "zehn", "elf", "zwölf")
            .forEachIndexed { index, word -> put(word, (index + 2).toString()) }
        listOf("halb", "halbe", "halber", "halbes").forEach { put(it, "0.5") }
        listOf("anderthalb", "eineinhalb").forEach { put(it, "1.5") }
    }

    private const val MAX_WORDS = 4
    private const val MAX_NAME_LENGTH = 40

    fun parse(text: String): List<ShoppingEntry> {
        val seen = mutableSetOf<String>()
        return text.split(SEPARATOR).mapNotNull { raw ->
            val part = raw.trim()
            if (part.isEmpty()) return@mapNotNull null
            val likely = looksLikeItem(part)
            val parsed = IngredientLineParser.parse(withNumber(withoutFillers(withoutMarkers(part))))
            val name = if (parsed.note.isNotEmpty()) "${parsed.food} (${parsed.note})" else parsed.food
            if (name.isBlank() || !seen.add(name.lowercase())) return@mapNotNull null
            ShoppingEntry(
                name = name,
                quantity = if (parsed.quantity > 0) parsed.quantity else 1.0,
                unit = parsed.unit,
                likelyItem = likely && name.length <= MAX_NAME_LENGTH,
            )
        }
    }

    // 2. Am Rohteil: Frage/Ausruf/Doppelpunkt am Ende, mehr als vier Wörter oder ein Gruß vorne.
    private fun looksLikeItem(part: String): Boolean {
        if (part.last() in "?:!") return false
        val words = part.split(WHITESPACE)
        if (words.size > MAX_WORDS) return false
        val firstWord = words.first().lowercase().trim { !it.isLetter() }
        return firstWord !in GREETINGS
    }

    private fun withoutMarkers(part: String): String = part
        .replace(NUMBERED_MARKER, "")
        .replace(LEADING_SYMBOLS, "")
        .replace(TRAILING_PUNCTUATION, "")
        .trim()

    private fun withoutFillers(part: String): String = part
        .replace(LEADING_FILLERS, "")
        .replace(TRAILING_FILLERS, "")
        .trim()

    private fun withNumber(part: String): String {
        val match = FIRST_WORD.find(part) ?: return part
        val number = NUMBER_WORDS[match.groupValues[1].lowercase()] ?: return part
        return "$number ${match.groupValues[2]}"
    }
}
