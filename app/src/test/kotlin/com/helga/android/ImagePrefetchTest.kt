package com.helga.android

import coil.network.HttpException
import com.helga.android.data.sync.prefetchImages
import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * sync A5: Der Bild-Download holt nur, was noch nicht im Cache liegt, und versucht ein Bild, das
 * auf dem Server fehlt (4xx), nicht endlos erneut.
 */
class ImagePrefetchTest {

    private fun response(code: Int): Response = Response.Builder()
        .request(Request.Builder().url("http://server/api/images/x.jpg").build())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("x")
        .build()

    @Test
    fun `cached images are not fetched again`() = runTest {
        val fetched = mutableListOf<String>()

        val retry = prefetchImages(
            urls = listOf("a", "b", "c"),
            isCached = { it == "a" || it == "b" },
            fetch = { fetched += it; null },
        )

        assertEquals(listOf("c"), fetched)
        assertFalse(retry)
    }

    @Test
    fun `missing image on the server is not retried`() = runTest {
        assertFalse(prefetchImages(listOf("a"), isCached = { false }, fetch = { HttpException(response(404)) }))
    }

    @Test
    fun `network and server errors are retried`() = runTest {
        assertTrue(prefetchImages(listOf("a"), isCached = { false }, fetch = { IOException() }))
        assertTrue(prefetchImages(listOf("a"), isCached = { false }, fetch = { HttpException(response(500)) }))
    }
}
