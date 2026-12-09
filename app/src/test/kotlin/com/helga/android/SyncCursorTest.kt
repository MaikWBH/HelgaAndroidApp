package com.helga.android

import com.helga.android.data.remote.dto.SyncPushRequest
import com.helga.android.data.remote.dto.hasRecords
import com.helga.android.data.sync.nextSyncCursor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * sync A7: Der Cursor darf nur lückenlos vorrücken. Der Server zählt pro Push genau +1 — liegt die
 * Push-Nummer weiter weg, hat ein anderes Gerät dazwischen etwas hochgeladen, das dieser Pull noch
 * nicht kannte.
 */
class SyncCursorTest {

    @Test
    fun `without push the pull cursor is kept`() = assertEquals(10L, nextSyncCursor(10L, null))

    @Test
    fun `push right after the pull advances to the push number`() = assertEquals(11L, nextSyncCursor(10L, 11L))

    @Test
    fun `push after a foreign commit keeps the pull cursor`() = assertEquals(10L, nextSyncCursor(10L, 12L))

    @Test
    fun `every list in the push body counts as a change`() {
        val lists = SyncPushRequest::class.java.declaredFields.filter { List::class.java.isAssignableFrom(it.type) }
        assertEquals(25, lists.size)
        assertFalse(SyncPushRequest(clientTs = 0L).hasRecords())
        lists.forEach { field ->
            val request = SyncPushRequest(clientTs = 0L)
            field.isAccessible = true
            field.set(request, listOf(Any()))
            assertTrue(field.name, request.hasRecords())
        }
    }
}
