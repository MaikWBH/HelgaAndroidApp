package com.helga.android

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Bewacht die Überdeckung durch die Navigationsleiste (Review wochenplan A17): `HelgaNavGraph`
 * polstert den NavHost nicht, sondern reicht die Höhe der Navigationsleiste nur als
 * `bottomPadding` an die Tabs weiter. Eine Hinweisleiste im Scaffold eines Tabs liegt ohne
 * dieses Padding hinter der Navigationsleiste — beim Wochenplan wäre „Rückgängig" nach
 * „Woche neu planen" unsichtbar. Reiner Quelltext-Abgleich wie [SyncCompletenessTest], weil
 * das Projekt keine UI-Tests hat.
 */
class BottomNavigationOverlapTest {

    private fun projectRoot(): File {
        var dir = File("").absoluteFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: error("settings.gradle.kts nicht gefunden – Testumgebung unerwartet")
        }
        return dir
    }

    @Test
    fun `every tab that receives bottomPadding lifts its snackbar host above the navigation bar`() {
        val uiSources = File(projectRoot(), "app/src/main/kotlin/com/helga/android/ui")
            .walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("bottomPadding: Dp") }
            .toList()
        val snackbarHosts = uiSources.flatMap { file ->
            Regex("""SnackbarHost\(([^)]*)\)""").findAll(file.readText()).map { file.name to it.value }.toList()
        }
        assertTrue("Keine SnackbarHost-Aufrufe in Tabs gefunden – Regex kaputt?", snackbarHosts.isNotEmpty())

        val hidden = snackbarHosts.filter { (_, call) -> "bottomPadding" !in call }
        assertTrue(
            "Diese Hinweisleisten liegen hinter der Navigationsleiste (bottomPadding fehlt): $hidden",
            hidden.isEmpty(),
        )
    }
}
