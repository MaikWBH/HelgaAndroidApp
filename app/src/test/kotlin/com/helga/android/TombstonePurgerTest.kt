package com.helga.android

import android.content.Context
import com.helga.android.data.local.dao.SyncDao
import com.helga.android.data.preferences.AppPreferences
import com.helga.android.data.sync.TombstonePurger
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** sync A8: höchstens einmal am Tag, Frist 30 Tage, Bilddateien nur im App-Ordner löschen. */
class TombstonePurgerTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val now = 1_800_000_000_000L
    private val syncDao = mockk<SyncDao>(relaxed = true)
    private val preferences = mockk<AppPreferences>(relaxed = true)

    private fun purger(): TombstonePurger {
        val files = File(tmp.root, "files").apply { mkdirs() }
        val context = mockk<Context> { every { filesDir } returns files }
        return TombstonePurger(syncDao, preferences, context)
    }

    @Test
    fun `purge runs at most once a day`() = runTest {
        coEvery { preferences.lastTombstonePurgeAt() } returns now - 3_600_000

        assertEquals(0, purger().purgeIfDue(now))

        coVerify(exactly = 0) { syncDao.purgeTombstones(any()) }
    }

    @Test
    fun `purge uses a cutoff of thirty days and remembers the run`() = runTest {
        coEvery { preferences.lastTombstonePurgeAt() } returns 0L

        purger().purgeIfDue(now)

        coVerify { syncDao.purgeTombstones(now - 30L * 24 * 60 * 60 * 1000) }
        coVerify { preferences.saveTombstonePurgeAt(now) }
    }

    @Test
    fun `image files of purged rows are deleted only inside the app folder`() = runTest {
        coEvery { preferences.lastTombstonePurgeAt() } returns 0L
        val purger = purger()
        val inside = File(tmp.root, "files/images/a.jpg").apply { parentFile?.mkdirs(); writeText("x") }
        val outside = File(tmp.root, "other.jpg").apply { writeText("x") }
        val escaping = File(tmp.root, "escape.jpg").apply { writeText("x") }
        coEvery { syncDao.purgeableRecipeImages(any()) } returns
            listOf(inside.path, outside.path, File(tmp.root, "files/images/../../escape.jpg").path)

        purger.purgeIfDue(now)

        assertFalse(inside.exists())
        assertTrue(outside.exists())
        assertTrue(escaping.exists())
    }
}
