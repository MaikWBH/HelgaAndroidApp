package com.helga.android.data.receipts

/** Werte von `ReceiptEntity.parseStatus`, die nur das Handy setzt (alle anderen kommen vom Server). */
object ReceiptParseStatus {
    /** Der Server hat das Foto abgelehnt (zu groß), ein neuer Versuch hilft nicht. */
    const val REJECTED = "rejected"

    /** Der Server kennt den Scan-Endpunkt nicht (404). Das Foto wartet, bis er aktualisiert ist. */
    const val SERVER_OUTDATED = "server_outdated"
}
