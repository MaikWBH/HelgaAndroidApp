package com.helga.android.data.remote

/**
 * Wie lange die App auf die Antwort eines KI-Aufrufs wartet (Sekunden), wenn sie vom Standard
 * abweicht. Das Lesen von bis zu drei Rezeptfotos darf länger dauern als der Server-Timeout von
 * 120 s — die App wartet 150 s, damit sie dessen Fehlermeldung noch bekommt.
 */
fun aiReadTimeoutSeconds(path: String): Int? =
    if (path.endsWith("api/ai/import-photo")) 150 else null
