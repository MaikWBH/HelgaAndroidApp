package com.helga.android

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Bewacht die Überdeckung durch die Navigationsleiste (Review wochenplan A17): `HelgaNavGraph`
 * polstert den NavHost einmal für alle Bildschirme. Fehlt das, liegen Hinweisleisten hinter der
 * Navigationsleiste — „Rückgängig" nach „Woche neu planen" wäre unsichtbar. Ein zusätzliches
 * `bottomPadding` in einem Tab würde dagegen doppelt polstern. Reiner Quelltext-Abgleich, weil das
 * Projekt keine UI-Tests hat.
 */
class BottomNavigationOverlapTest {

    private fun projectRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts nicht gefunden – Testumgebung unerwartet")
        }
        return dir
    }

    private val sources get() = File(projectRoot(), "app/src/main/kotlin/com/helga/android")

    @Test
    fun `the nav host keeps every screen above the navigation bar`() {
        val navGraph = File(sources, "HelgaNavGraph.kt").readText()
        val scaffoldContent = navGraph.substringAfter(") { padding ->", missingDelimiterValue = "")
        assertTrue("NavHost ohne Polsterung des Scaffolds", ".padding(padding)" in scaffoldContent.take(800))
    }

    @Test
    fun `no tab adds the navigation bar height a second time`() {
        val doubled = sources.walkTopDown()
            .filter { it.isFile && it.extension == "kt" && "bottomPadding" in it.readText() }
            .map { it.name }.toList()
        assertTrue("Doppelte Polsterung über bottomPadding: $doubled", doubled.isEmpty())
    }
}
