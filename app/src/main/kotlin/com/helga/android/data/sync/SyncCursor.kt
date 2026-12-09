package com.helga.android.data.sync

/**
 * Neuer Sync-Cursor nach einem Abgleich (sync A7).
 *
 * Der Server vergibt pro Push genau eine neue Commit-Nummer (`server/app/sync.py`,
 * `seq = seq + 1`). Folgt die Push-Nummer direkt auf die Pull-Nummer, lag kein fremder Commit
 * dazwischen — dann darf der Cursor auf die Push-Nummer springen. Liegt sie weiter weg, hat ein
 * anderes Gerät zwischen Pull und Push etwas hochgeladen, das dieser Pull noch nicht kannte; der
 * Cursor bleibt auf der Pull-Nummer, und der nächste Pull holt es nach. Ohne Push gilt die
 * Pull-Nummer.
 */
fun nextSyncCursor(pullTs: Long, pushTs: Long?): Long =
    if (pushTs != null && pushTs == pullTs + 1) pushTs else pullTs
