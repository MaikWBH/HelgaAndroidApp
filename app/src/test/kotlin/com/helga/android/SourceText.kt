package com.helga.android

import java.io.File

/**
 * Liest den Quelltext einer Funktion aus `app/src/main/kotlin/com/helga/android/<file>` und liefert
 * den Text vom letzten `@Query(` vor `fun <function>` bis zu dieser Zeile — für Tests, die SQL
 * ohne Room-Laufzeit prüfen (wie [TombstonePurgeCompletenessTest]).
 */
internal fun querySource(file: String, function: String): String {
    var dir = File("").absoluteFile
    while (!File(dir, "settings.gradle.kts").exists()) {
        dir = dir.parentFile ?: error("settings.gradle.kts nicht gefunden – Testumgebung unerwartet")
    }
    val text = File(dir, "app/src/main/kotlin/com/helga/android/$file").readText()
    val funIndex = text.indexOf(Regex("""fun $function\b""").find(text)?.value ?: error("fun $function nicht in $file"))
    val start = text.lastIndexOf("@Query(", funIndex)
    require(start >= 0) { "Kein @Query( vor fun $function in $file" }
    return text.substring(start, funIndex)
}
