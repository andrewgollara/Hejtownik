package pl.hejtownik.android.mediasave

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.ui.media.messageRes
import pl.hejtownik.android.ui.media.toStatusUi
import pl.hejtownik.designsystem.component.SaveStatusUi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaSaveUiMappingTest {

    @Test
    fun everyFailureHasItsOwnSentence() {
        val ids = SaveFailure.entries.map { it.messageRes() }
        assertEquals(SaveFailure.entries.size, ids.toSet().size)
        assertTrue(ids.all { it != 0 })
    }

    @Test
    fun theViewerSeesTheStateAsItsOwnStatus() {
        assertEquals(SaveStatusUi.Idle, MediaSaveState.Idle.toStatusUi { "x" })
        assertEquals(SaveStatusUi.Saving(0.5f), MediaSaveState.Saving("u", 5, 10).toStatusUi { "x" })
        assertEquals(SaveStatusUi.Saving(null), MediaSaveState.Saving("u", 5, null).toStatusUi { "x" })
        assertEquals(SaveStatusUi.Saved, MediaSaveState.Saved("u", "content://x", "image/png").toStatusUi { "x" })
        assertEquals(SaveStatusUi.Failed("zły: Network"), MediaSaveState.Failed("u", SaveFailure.Network).toStatusUi { "zły: $it" })
    }

    @Test
    fun onlyAndroidNineNeedsTheStoragePermission() {
        assertTrue(needsLegacyStoragePermission(28))
        assertFalse(needsLegacyStoragePermission(29))
        assertFalse(needsLegacyStoragePermission(36))
    }

    @Test
    fun aDeniedPermissionIsAFailureNotASave() = runTest {
        val c = MediaSaveController(MediaSaver(FakeFetcher(), FakeGallery()), TestScope())
        c.denied("https://cdn.hejto.pl/a.jpg")
        assertEquals(MediaSaveState.Failed("https://cdn.hejto.pl/a.jpg", SaveFailure.PermissionDenied), c.state.value)
    }
}

class OpenSavedMediaTest {
    @Test
    fun onlyOurOwnGalleryEntriesOfPictureOrVideoTypeAreOpened() {
        assertTrue(isOpenableSavedMedia("content://media/external_primary/images/media/42", "image/jpeg"))
        assertTrue(isOpenableSavedMedia("content://media/external/video/media/7", "video/mp4"))
        assertFalse(isOpenableSavedMedia("https://cdn.hejto.pl/a.jpg", "image/jpeg"))
        assertFalse(isOpenableSavedMedia("file:///sdcard/a.jpg", "image/jpeg"))
        assertFalse(isOpenableSavedMedia("content://other.app.provider/1", "image/jpeg"))
        assertFalse(isOpenableSavedMedia("content://media/external/file/1", "application/vnd.android.package-archive"))
    }
}
