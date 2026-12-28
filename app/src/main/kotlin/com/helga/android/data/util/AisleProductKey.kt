package com.helga.android.data.util

/**
 * Bildet für Produktnamen einen stabilen Lookup-Schlüssel für die Gang-Zuordnung — unabhängig von
 * Groß-/Kleinschreibung, Mengen ("2 Milch", "Milch 3,5%"), Klammerzusätzen ("Tomaten (klein)") und einfacher Singular-/Pluralform
 * ("Tomate" vs. "Tomaten"). Kein echter Lemmatisierer, nur ein gefaltetes Suffix: entscheidend ist
 * nicht die grammatikalisch korrekte Grundform, sondern dass Schreib- und Lesepfad denselben
 * Schlüssel treffen. Muss deshalb an beiden Stellen identisch angewendet werden
 * (`StoreRepository.rememberAisle`/`AisleAssigner.resolveLocal`).
 */
object AisleProductKey {
    private val TRAILING_NOTE_RE = Regex("""\s*\([^()]*\)\s*$""")
    private const val UNIT = "x|×|%|kg|g|gramm|mg|l|liter|ml|cl|st|stk|stück|pkg|pck|packung|packungen|päckchen|" +
        "dose|dosen|flasche|flaschen|glas|gläser|becher|beutel|bund|kiste|kisten|kasten|kästen|netz|tüte|tüten"
    private const val AMOUNT = "\\d+(?:[.,]\\d+)?"
    private val LEADING_AMOUNT_RE = Regex("^$AMOUNT\\s*(?:(?:$UNIT)\\.?\\s+|\\s)(?=\\S)")
    private val TRAILING_AMOUNT_RE = Regex("(?<=\\S)\\s+$AMOUNT\\s*(?:$UNIT)?\\.?$")
    private val WHITESPACE_RE = Regex("""\s+""")

    // Längster Treffer zuerst, damit "en" vor dem kürzeren "n" geprüft wird.
    private val PLURAL_SUFFIXES = listOf("en", "er", "n", "e")
    private const val MIN_STEM_LENGTH = 3

    fun normalize(raw: String): String {
        var key = raw.trim().lowercase().replace(TRAILING_NOTE_RE, "").trim()
        key = WHITESPACE_RE.replace(key, " ")
        key = key.replace(LEADING_AMOUNT_RE, "").replace(TRAILING_AMOUNT_RE, "")
        val suffix = PLURAL_SUFFIXES.firstOrNull { key.endsWith(it) && key.length - it.length >= MIN_STEM_LENGTH }
        if (suffix != null) key = key.dropLast(suffix.length)
        return key
    }
}
