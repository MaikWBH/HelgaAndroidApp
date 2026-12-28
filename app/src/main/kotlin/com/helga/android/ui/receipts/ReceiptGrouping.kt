package com.helga.android.ui.receipts

import com.helga.android.data.local.entity.ReceiptEntity
import com.helga.android.data.receipts.ReceiptDates
import com.helga.android.data.receipts.ReceiptParseStatus
import java.time.ZoneId

/** Auswertungsstatus eines Bons für die Anzeige (ein Chip pro Zeile). */
enum class ReceiptStatusKind { PROVISIONAL, REVIEW, FAILED }

/** `failed` hat Vorrang vor `provisional`, dieser vor `review`; fertige Bons haben keinen Chip. */
fun receiptStatusKind(receipt: ReceiptEntity): ReceiptStatusKind? = when {
    readingFailed(receipt) || receipt.parseStatus == ReceiptParseStatus.REJECTED -> ReceiptStatusKind.FAILED
    receipt.status == "provisional" -> ReceiptStatusKind.PROVISIONAL
    receipt.status == "review" -> ReceiptStatusKind.REVIEW
    else -> null
}

/** Von Hand bestätigte Bons sind fertig, auch wenn der Server vorher gescheitert ist. */
private fun readingFailed(receipt: ReceiptEntity) =
    receipt.parseStatus == "failed" && receipt.status in setOf("provisional", "review")

/**
 * Hinweis über einem Bon, der noch nicht fertig ausgewertet ist. [editable]: Vom Server kommt nichts mehr,
 * die Werte vom Handy lassen sich von Hand berichtigen.
 */
enum class ReceiptBanner(val editable: Boolean) {
    WAITING_FOR_UPLOAD(false),
    SERVER_OUTDATED(false),
    PROCESSING(false),
    FAILED(true),
    REJECTED(true),
    PHOTO_MISSING(true),
    REVIEW(true),
}

fun receiptBanner(receipt: ReceiptEntity): ReceiptBanner? = when {
    receipt.parseStatus == ReceiptParseStatus.REJECTED -> ReceiptBanner.REJECTED
    readingFailed(receipt) -> ReceiptBanner.FAILED
    receipt.status == "review" -> ReceiptBanner.REVIEW
    receipt.status != "provisional" -> null
    receipt.parseStatus == ReceiptParseStatus.SERVER_OUTDATED -> ReceiptBanner.SERVER_OUTDATED
    receipt.pendingUpload == 1 -> ReceiptBanner.WAITING_FOR_UPLOAD
    receipt.imagePath.isBlank() -> ReceiptBanner.PHOTO_MISSING
    else -> ReceiptBanner.PROCESSING
}

/** `YYYY-MM` aus dem gedruckten Tag, sonst aus dem Kaufzeitpunkt; unbekannt → leer. */
fun receiptMonthKey(receipt: ReceiptEntity, zone: ZoneId = ZoneId.systemDefault()): String {
    val day = receipt.purchaseDay.takeIf { ReceiptDates.isValidDay(it) }
        ?: ReceiptDates.epochMsToDay(receipt.purchaseDate, zone)
    return day.take(7)
}

/** Gruppiert die (bereits nach Datum absteigend sortierte) Liste nach Monat, Reihenfolge bleibt erhalten. */
fun groupReceiptsByMonth(
    receipts: List<ReceiptEntity>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Pair<String, List<ReceiptEntity>>> {
    val groups = LinkedHashMap<String, MutableList<ReceiptEntity>>()
    receipts.forEach { groups.getOrPut(receiptMonthKey(it, zone)) { mutableListOf() }.add(it) }
    return groups.map { it.key to it.value }
}
