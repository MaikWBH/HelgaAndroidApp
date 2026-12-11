package com.helga.android

import com.helga.android.data.remote.aiReadTimeoutSeconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiTimeoutsTest {
    @Test fun `photo import waits longer than the server`() {
        assertEquals(150, aiReadTimeoutSeconds("/api/ai/import-photo"))
        assertEquals(150, aiReadTimeoutSeconds("/helga/api/ai/import-photo"))
        assertNull(aiReadTimeoutSeconds("/api/ai/import-url"))
        assertNull(aiReadTimeoutSeconds("/api/sync"))
    }
}
