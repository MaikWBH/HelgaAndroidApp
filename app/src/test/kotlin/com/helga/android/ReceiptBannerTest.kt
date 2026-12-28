package com.helga.android

import com.helga.android.data.local.entity.ReceiptEntity
import com.helga.android.data.receipts.ReceiptParseStatus
import com.helga.android.ui.receipts.ReceiptBanner
import com.helga.android.ui.receipts.ReceiptStatusKind
import com.helga.android.ui.receipts.receiptBanner
import com.helga.android.ui.receipts.receiptStatusKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Der Hinweis am Bon sagt, woran die Auswertung wirklich hängt (bons-kosten A5). */
class ReceiptBannerTest {

    private fun receipt(status: String = "provisional", parse: String = "none", pending: Int = 0, image: String = "x.jpg") =
        ReceiptEntity(id = "r", status = status, parseStatus = parse, pendingUpload = pending, imagePath = image)

    @Test
    fun `every reason has its own hint`() {
        assertEquals(ReceiptBanner.WAITING_FOR_UPLOAD, receiptBanner(receipt(pending = 1, image = "")))
        assertEquals(
            ReceiptBanner.SERVER_OUTDATED,
            receiptBanner(receipt(parse = ReceiptParseStatus.SERVER_OUTDATED, pending = 1, image = "")),
        )
        assertEquals(ReceiptBanner.PROCESSING, receiptBanner(receipt(parse = "queued")))
        assertEquals(ReceiptBanner.PROCESSING, receiptBanner(receipt(parse = "running")))
        assertEquals(ReceiptBanner.FAILED, receiptBanner(receipt(parse = "failed")))
        assertEquals(ReceiptBanner.REJECTED, receiptBanner(receipt(parse = "rejected", image = "")))
        assertEquals(ReceiptBanner.PHOTO_MISSING, receiptBanner(receipt(image = "")))
        assertEquals(ReceiptBanner.REVIEW, receiptBanner(receipt(status = "review", parse = "done")))
    }

    @Test
    fun `finished receipts have no hint, even if the reading had failed before`() {
        assertNull(receiptBanner(receipt(status = "confirmed", parse = "done")))
        assertNull(receiptBanner(receipt(status = "scanned", parse = "none", image = "")))
        assertNull(receiptBanner(receipt(status = "confirmed", parse = "failed")))
        assertNull(receiptStatusKind(receipt(status = "confirmed", parse = "failed")))
    }

    @Test
    fun `only hopeless provisional receipts can be edited by hand`() {
        assertTrue(ReceiptBanner.FAILED.editable)
        assertTrue(ReceiptBanner.REJECTED.editable)
        assertTrue(ReceiptBanner.PHOTO_MISSING.editable)
        assertFalse(ReceiptBanner.PROCESSING.editable)
        assertFalse(ReceiptBanner.WAITING_FOR_UPLOAD.editable)
        assertFalse(ReceiptBanner.SERVER_OUTDATED.editable)
    }

    @Test
    fun `outdated server still counts as provisional in the list`() {
        assertEquals(
            ReceiptStatusKind.PROVISIONAL,
            receiptStatusKind(receipt(parse = ReceiptParseStatus.SERVER_OUTDATED, pending = 1)),
        )
    }
}
