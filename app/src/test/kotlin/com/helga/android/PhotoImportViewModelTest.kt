package com.helga.android

import androidx.lifecycle.SavedStateHandle
import com.helga.android.data.remote.SyncApi
import com.helga.android.data.remote.ApiProvider
import com.helga.android.data.repository.AiRepository
import com.helga.android.data.remote.dto.ImportedRecipeDto
import com.helga.android.data.remote.dto.PhotoImportImage
import com.helga.android.data.remote.dto.PhotoImportRequest
import com.helga.android.data.repository.ImportedRecipeSaver
import com.helga.android.data.util.RecipePhotoEncoder
import com.helga.android.ui.recipes.PhotoImportStatus
import com.helga.android.ui.recipes.PhotoImportViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

/** Rezept abfotografieren (rezepte A14). */
@OptIn(ExperimentalCoroutinesApi::class)
class PhotoImportViewModelTest {

    private val api = mockk<SyncApi>()
    private val aiRepository = AiRepository(mockk<ApiProvider> { coEvery { api() } returns api })
    private val encoder = mockk<RecipePhotoEncoder> {
        coEvery { encode("a") } returns "A"
        coEvery { encode("b") } returns "B"
        coEvery { encode("c") } returns "C"
    }
    private val saver = mockk<ImportedRecipeSaver>(relaxed = true)
    private val handle = SavedStateHandle()

    @Before fun setUp() { Dispatchers.setMain(UnconfinedTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm() = PhotoImportViewModel(handle, aiRepository, encoder, saver)

    @Test fun `at most three photos are kept`() {
        val vm = vm()
        vm.addPhotos(listOf("a", "b"))
        vm.addPhotos(listOf("b", "c", "d"))
        assertEquals(listOf("a", "b", "c"), vm.state.value.photos)
    }

    @Test fun `photos survive a restart of the screen`() {
        vm().addPhotos(listOf("a", "b"))
        assertEquals(listOf("a", "b"), vm().state.value.photos)
    }

    @Test fun `all photos go to the server in one request`() = runTest {
        val dto = ImportedRecipeDto(name = "Suppe")
        coEvery { api.importFromPhotos(any()) } returns dto
        val vm = vm().apply { addPhotos(listOf("a", "b")); recognize() }
        coVerify(exactly = 1) { api.importFromPhotos(PhotoImportRequest(listOf(PhotoImportImage("A"), PhotoImportImage("B")))) }
        assertEquals(PhotoImportStatus.Success(dto), vm.state.value.status)
    }

    @Test fun `unreadable photo stops before calling the server`() = runTest {
        coEvery { encoder.encode("b") } returns null
        val vm = vm().apply { addPhotos(listOf("a", "b")); recognize() }
        assertEquals(PhotoImportStatus.Failed(R.string.photo_import_unreadable), vm.state.value.status)
        coVerify(exactly = 0) { api.importFromPhotos(any()) }
    }

    @Test fun `server without photo endpoint shows update hint`() = runTest {
        coEvery { api.importFromPhotos(any()) } throws HttpException(Response.error<Any>(404, "".toResponseBody(null)))
        val vm = vm().apply { addPhotos(listOf("a")); recognize() }
        assertEquals(PhotoImportStatus.Failed(R.string.photo_import_server_too_old), vm.state.value.status)
    }

    @Test fun `server message is shown as it is`() = runTest {
        val body = """{"detail":"Auf den Fotos wurde kein Rezept erkannt"}""".toResponseBody(null)
        coEvery { api.importFromPhotos(any()) } throws HttpException(Response.error<Any>(422, body))
        val vm = vm().apply { addPhotos(listOf("a")); recognize() }
        assertEquals(
            PhotoImportStatus.Failed(R.string.photo_import_failed, "Auf den Fotos wurde kein Rezept erkannt"),
            vm.state.value.status,
        )
    }

    @Test fun `offline says server unreachable`() = runTest {
        coEvery { api.importFromPhotos(any()) } throws IOException("offline")
        val vm = vm().apply { addPhotos(listOf("a")); recognize() }
        assertEquals(PhotoImportStatus.Failed(R.string.photo_import_unreachable), vm.state.value.status)
    }

    @Test fun `saving opens the new recipe`() = runTest {
        val dto = ImportedRecipeDto(name = "Suppe")
        coEvery { saver.save(dto) } returns "r9"
        var opened: String? = null
        vm().save(dto) { opened = it }
        assertEquals("r9", opened)
    }
}
