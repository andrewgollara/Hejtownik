package pl.hejtownik.android.mediasave

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val IMG = "https://cdn.hejto.pl/uploads/posts/images/1200x900/abc123.jpg"
private const val VID = "https://cdn.hejto.pl/uploads/posts/videos/clip42.mp4"

@OptIn(ExperimentalCoroutinesApi::class)
class MediaSaverTest {

    private fun saver(fetcher: MediaFetcher, gallery: MediaGallery, imageMax: Long = 1000, videoMax: Long = 5000) =
        MediaSaver(fetcher, gallery, imageMaxBytes = imageMax, videoMaxBytes = videoMax)

    @Test
    fun aPictureIsCopiedByteForByteIntoThePicturesEntryAndCommitted() = runTest {
        val bytes = ByteArray(37) { it.toByte() }
        val gallery = FakeGallery()
        val result = saver(FakeFetcher(FakeBody(bytes, "image/jpeg")), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        val saved = assertIs<SaveResult.Saved>(result)
        val entry = gallery.entries.single()
        assertContentEquals(bytes, entry.bytes.toByteArray())
        assertTrue(entry.committed)
        assertFalse(entry.aborted)
        assertEquals("image/jpeg", entry.mime)
        assertEquals("hejto-abc123.jpg", entry.name)
        assertEquals(MediaKind.Image, entry.kind)
        assertEquals("content://fake/hejto-abc123.jpg", saved.uri)
        assertEquals("image/jpeg", saved.mime)
    }

    @Test
    fun aGifAndAVideoKeepTheirFormat() = runTest {
        val gif = FakeGallery()
        saver(FakeFetcher(FakeBody(ByteArray(5), "image/gif")), gif).save(saveRequestOrNull("https://cdn.hejto.pl/a/loop.gif", MediaKind.Image)!!) { _, _ -> }
        assertEquals("hejto-loop.gif", gif.entries.single().name)
        assertEquals("image/gif", gif.entries.single().mime)
        val video = FakeGallery()
        saver(FakeFetcher(FakeBody(ByteArray(5), "video/mp4")), video).save(saveRequestOrNull(VID, MediaKind.Video)!!) { _, _ -> }
        assertEquals("hejto-clip42.mp4", video.entries.single().name)
        assertEquals(MediaKind.Video, video.entries.single().kind)
    }

    @Test
    fun progressIsReportedWithTheDeclaredTotal() = runTest {
        val seen = mutableListOf<Pair<Long, Long?>>()
        saver(FakeFetcher(FakeBody(ByteArray(10), "image/png")), FakeGallery()).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { done, total -> seen += done to total }
        assertEquals(10L, seen.last().first)
        assertEquals(10L, seen.last().second)
        assertTrue(seen.map { it.first }.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test
    fun aDeclaredSizeOverTheCapIsRefusedBeforeAnythingIsCreated() = runTest {
        val gallery = FakeGallery()
        val result = saver(FakeFetcher(FakeBody(ByteArray(10), "image/png", contentLength = 1001)), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.TooLarge), result)
        assertTrue(gallery.entries.isEmpty())
    }

    @Test
    fun aBodyThatGrowsPastTheCapIsCutAndTheEntryRemoved() = runTest {
        val gallery = FakeGallery()
        val result = saver(FakeFetcher(FakeBody(ByteArray(2000), "image/png", contentLength = null)), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.TooLarge), result)
        assertTrue(gallery.entries.single().aborted)
        assertFalse(gallery.entries.single().committed)
    }

    @Test
    fun aVideoMayBeBiggerThanAPicture() = runTest {
        val gallery = FakeGallery()
        val result = saver(FakeFetcher(FakeBody(ByteArray(3000), "video/mp4")), gallery).save(saveRequestOrNull(VID, MediaKind.Video)!!) { _, _ -> }
        assertIs<SaveResult.Saved>(result)
    }

    @Test
    fun aTypeThatIsNotMediaOfTheAskedKindIsRefused() = runTest {
        for ((kind, url, type) in listOf(
            Triple(MediaKind.Image, IMG, "text/html"),
            Triple(MediaKind.Image, IMG, "video/mp4"),
            Triple(MediaKind.Video, VID, "image/png"),
            Triple(MediaKind.Image, IMG, "image/svg+xml"),
        )) {
            val gallery = FakeGallery()
            val result = saver(FakeFetcher(FakeBody(ByteArray(3), type)), gallery).save(saveRequestOrNull(url, kind)!!) { _, _ -> }
            assertEquals(SaveResult.Failed(SaveFailure.BadType), result, type)
            assertTrue(gallery.entries.isEmpty())
        }
    }

    @Test
    fun aGenericTypeFallsBackToTheExtensionOfTheAddress() = runTest {
        val gallery = FakeGallery()
        saver(FakeFetcher(FakeBody(ByteArray(3), "application/octet-stream")), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals("image/jpeg", gallery.entries.single().mime)
    }

    @Test
    fun aMissingTypeWithoutAKnownExtensionIsRefused() = runTest {
        val result = saver(FakeFetcher(FakeBody(ByteArray(3), null)), FakeGallery()).save(saveRequestOrNull("https://cdn.hejto.pl/a/b", MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.BadType), result)
    }

    @Test
    fun aLostConnectionRemovesThePartialFile() = runTest {
        val gallery = FakeGallery()
        val result = saver(FakeFetcher(FakeBody(ByteArray(40), "image/png", failAfter = 8)), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.Network), result)
        assertTrue(gallery.entries.single().aborted)
    }

    @Test
    fun aFetchFailureAndAServerStatusAreNamed() = runTest {
        for ((failure, expected) in listOf(
            MediaFetchException(MediaFetchProblem.Network) to SaveFailure.Network,
            MediaFetchException(MediaFetchProblem.NotFound) to SaveFailure.NotFound,
            MediaFetchException(MediaFetchProblem.Refused) to SaveFailure.Refused,
            MediaFetchException(MediaFetchProblem.TooLarge) to SaveFailure.TooLarge,
        )) {
            val result = saver(FakeFetcher(failure = failure), FakeGallery()).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
            assertEquals(SaveResult.Failed(expected), result)
        }
    }

    @Test
    fun aGalleryThatCannotCreateOrCommitIsAStorageFailure() = runTest {
        val noRoom = saver(FakeFetcher(FakeBody(ByteArray(3), "image/png")), FakeGallery(failOnCreate = true)).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.Storage), noRoom)
    }

    @Test
    fun cancellingRemovesThePartialFileAndRethrows() = runTest {
        val gallery = FakeGallery()
        val gate = CompletableDeferred<Unit>()
        val body = FakeBody(ByteArray(40), "image/png", failAfter = null, beforeRead = { if (gallery.entries.singleOrNull()?.bytes?.size() == 8) gate.await() })
        var thrown: Throwable? = null
        val job = launch {
            try {
                saver(FakeFetcher(body), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
            } catch (e: CancellationException) {
                thrown = e
                throw e
            }
        }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()
        assertNotNull(thrown)
        assertTrue(gallery.entries.single().aborted)
        assertFalse(gallery.entries.single().committed)
    }

    @Test
    fun onlyHttpsAddressesOnHejtoHostsAreSavable() {
        assertNotNull(saveRequestOrNull(IMG, MediaKind.Image))
        assertNotNull(saveRequestOrNull("https://hejto.pl/uploads/x.png", MediaKind.Image))
        for (bad in listOf(
            "http://cdn.hejto.pl/a.jpg",
            "https://evil.example/a.jpg",
            "https://hejto.pl.evil.example/a.jpg",
            "https://nothejto.pl/a.jpg",
            "https://user:pw@cdn.hejto.pl/a.jpg",
            "https://cdn.hejto.pl:8443/a.jpg",
            "file:///sdcard/a.jpg",
            "content://media/1",
            "javascript:alert(1)",
            "",
            " https://cdn.hejto.pl/a.jpg",
        )) assertNull(saveRequestOrNull(bad, MediaKind.Image), bad)
    }

    @Test
    fun theFileNameComesFromTheMediaIdAndTheMimeOnly() {
        assertEquals("hejto-abc123.jpg", mediaFileName(IMG, "image/jpeg"))
        assertEquals("hejto-abc123.png", mediaFileName(IMG, "image/png"))
        assertEquals("hejto-abc123.webp", mediaFileName(IMG + "?v=2#x", "image/webp"))

        assertTrue(mediaFileName("https://cdn.hejto.pl/a/..%2F..%2Fx.jpg", "image/jpeg").matches(Regex("hejto-[A-Za-z0-9_-]{1,80}\\.jpg")))
        assertEquals("hejto.jpg", mediaFileName("https://cdn.hejto.pl/", "image/jpeg"))
        assertTrue(mediaFileName("https://cdn.hejto.pl/" + "a".repeat(500) + ".jpg", "image/jpeg").length <= 100)
    }

    @Test
    fun anUnexpectedExceptionStillRemovesThePendingEntryAndIsRethrown() = runTest {
        val gallery = FakeGallery()
        val body = FakeBody(ByteArray(40), "image/png", failAfter = 8, failWith = IllegalStateException("boom"))
        val thrown = try {
            saver(FakeFetcher(body), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
            null
        } catch (e: IllegalStateException) {
            e
        }
        assertEquals("boom", thrown?.message)
        assertTrue(gallery.entries.single().aborted)
    }

    @Test
    fun aFullDiskIsAWriteFailureNotANetworkOne() = runTest {
        val gallery = FakeGallery(failOnWrite = true)
        val result = saver(FakeFetcher(FakeBody(ByteArray(40), "image/png")), gallery).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.Write), result)
        assertTrue(gallery.entries.single().aborted)
    }

    @Test
    fun aBodyThatInflatesPastTheCapIsCutByTheSaversOwnCount() = runTest {

        val packed = java.io.ByteArrayOutputStream().also { out -> java.util.zip.GZIPOutputStream(out).use { it.write(ByteArray(200_000)) } }.toByteArray()
        val inflated = java.util.zip.GZIPInputStream(packed.inputStream()).readBytes()
        val gallery = FakeGallery()
        val body = FakeBody(inflated, "image/png", contentLength = packed.size.toLong(), chunk = 4096)
        val result = saver(FakeFetcher(body), gallery, imageMax = 100_000).save(saveRequestOrNull(IMG, MediaKind.Image)!!) { _, _ -> }
        assertEquals(SaveResult.Failed(SaveFailure.TooLarge), result)
        assertTrue(gallery.entries.single().aborted)
    }
}

class PendingEntryTest {
    @Test
    fun aPublishThatChangedNothingFailsAndRemovesTheEntry() {
        var removed = false
        val entry = pendingEntry(publish = { 0 }, remove = { removed = true })
        val failed = try {
            entry.commit()
            false
        } catch (e: MediaGalleryException) {
            true
        }
        assertTrue(failed)
        assertTrue(removed)
    }

    @Test
    fun aPublishedEntryReturnsItsAddressAndIsNotRemoved() {
        var removed = false
        val entry = pendingEntry(publish = { 1 }, remove = { removed = true })
        assertEquals("content://media/external/images/media/9", entry.commit())
        assertFalse(removed)
    }

    @Test
    fun abortRemovesTheEntry() {
        var removed = false
        pendingEntry(publish = { 1 }, remove = { removed = true }).abort()
        assertTrue(removed)
    }

    private fun pendingEntry(publish: () -> Int, remove: () -> Unit) =
        PendingEntry(java.io.ByteArrayOutputStream(), "content://media/external/images/media/9", publish, remove)
}
