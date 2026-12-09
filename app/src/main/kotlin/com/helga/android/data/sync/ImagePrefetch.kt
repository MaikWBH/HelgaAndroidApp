package com.helga.android.data.sync

import coil.network.HttpException
import timber.log.Timber

/**
 * Lädt Bilder vorab in den Cache (sync A5). Was schon im Cache liegt, wird nicht erneut geholt.
 * [fetch] liefert `null` bei Erfolg, sonst den Fehler. Fehlt ein Bild auf dem Server (HTTP
 * 400–499), gilt es als erledigt – ein neuer Versuch brächte dasselbe Ergebnis.
 *
 * @return `true`, wenn der Worker es später erneut versuchen soll (Netz- oder Serverfehler).
 */
internal suspend fun prefetchImages(
    urls: List<String>,
    isCached: (String) -> Boolean,
    fetch: suspend (String) -> Throwable?,
): Boolean {
    var retry = false
    for (url in urls) {
        if (isCached(url)) continue
        val error = fetch(url) ?: continue
        if (error is HttpException && error.response.code in 400..499) {
            Timber.i("Bild fehlt auf dem Server (HTTP ${error.response.code}), kein neuer Versuch: $url")
        } else {
            Timber.w(error, "Bild-Download fehlgeschlagen: $url")
            retry = true
        }
    }
    return retry
}
