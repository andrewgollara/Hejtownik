package pl.hejtownik.android.mediasave

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val IMG = "https://cdn.hejto.pl/uploads/posts/images/1200x900/abc123.jpg"

@OptIn(ExperimentalCoroutinesApi::class)
class MediaSaveControllerTest {

    private fun controller(scope: TestScope, fetcher: MediaFetcher, gallery: FakeGallery = FakeGallery()) =
        MediaSaveController(MediaSaver(fetcher, gallery, imageMaxBytes = 1000, videoMaxBytes = 5000), scope)

    @Test
    fun startsIdle() = runTest {
        assertEquals(MediaSaveState.Idle, controller(this, FakeFetcher(FakeBody(ByteArray(1), "image/png"))).state.value)
    }

    @Test
    fun aSuccessfulSaveEndsSavedWithTheEntryUri() = runTest(UnconfinedTestDispatcher()) {
        val c = controller(this, FakeFetcher(FakeBody(ByteArray(9), "image/png")))
        c.start(IMG, MediaKind.Image)
        advanceUntilIdle()
        val saved = assertIs<MediaSaveState.Saved>(c.state.value)
        assertEquals("content://fake/hejto-abc123.png", saved.uri)
        assertEquals("image/png", saved.mime)
        assertEquals(IMG, saved.url)
    }

    @Test
    fun anAddressThatIsNotAllowedFailsAtOnceAndNothingIsRequested() = runTest {
        val fetcher = FakeFetcher(FakeBody(ByteArray(1), "image/png"))
        val c = controller(this, fetcher)
        c.start("https://evil.example/a.png", MediaKind.Image)
        advanceUntilIdle()
        assertEquals(MediaSaveState.Failed("https://evil.example/a.png", SaveFailure.Refused), c.state.value)
        assertTrue(fetcher.requested.isEmpty())
    }

    @Test
    fun aFailureIsShownAndCanBeDismissed() = runTest(UnconfinedTestDispatcher()) {
        val c = controller(this, FakeFetcher(failure = MediaFetchException(MediaFetchProblem.Network)))
        c.start(IMG, MediaKind.Image)
        advanceUntilIdle()
        assertEquals(MediaSaveState.Failed(IMG, SaveFailure.Network), c.state.value)
        c.dismiss()
        assertEquals(MediaSaveState.Idle, c.state.value)
    }

    @Test
    fun cancellingWhileSavingGoesBackToIdleAndRemovesThePartialFile() = runTest(UnconfinedTestDispatcher()) {
        val gallery = FakeGallery()
        val gate = CompletableDeferred<Unit>()
        val body = FakeBody(ByteArray(40), "image/png", beforeRead = { if (gallery.entries.singleOrNull()?.bytes?.size() == 8) gate.await() })
        val c = controller(this, FakeFetcher(body), gallery)
        c.start(IMG, MediaKind.Image)
        advanceUntilIdle()
        assertIs<MediaSaveState.Saving>(c.state.value)
        c.cancel()
        advanceUntilIdle()
        assertEquals(MediaSaveState.Idle, c.state.value)
        assertTrue(gallery.entries.single().aborted)
    }

    @Test
    fun aSecondStartWhileSavingIsIgnored() = runTest(UnconfinedTestDispatcher()) {
        val gallery = FakeGallery()
        val gate = CompletableDeferred<Unit>()
        val fetcher = FakeFetcher(FakeBody(ByteArray(40), "image/png", beforeRead = { gate.await() }))
        val c = controller(this, fetcher, gallery)
        c.start(IMG, MediaKind.Image)
        c.start(IMG, MediaKind.Image)
        assertEquals(1, fetcher.requested.size)
        gate.complete(Unit)
        advanceUntilIdle()
        assertIs<MediaSaveState.Saved>(c.state.value)
    }

    @Test
    fun progressIsPublishedWhileSaving() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        var reads = 0
        val body = FakeBody(ByteArray(40), "image/png", beforeRead = { if (++reads == 4) gate.await() })
        val c = controller(this, FakeFetcher(body))
        c.start(IMG, MediaKind.Image)
        advanceUntilIdle()
        val saving = assertIs<MediaSaveState.Saving>(c.state.value)
        assertEquals(40L, saving.total)
        assertTrue(saving.done in 1..39)
        assertTrue(saving.fraction!! in 0f..1f)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun aSaveWhileAnotherRunsIsRefusedAndTheRunningOneIsUntouched() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val c = controller(this, FakeFetcher(FakeBody(ByteArray(40), "image/png", beforeRead = { gate.await() })))
        assertTrue(c.start(IMG, MediaKind.Image))
        assertEquals(false, c.start("https://cdn.hejto.pl/other.png", MediaKind.Image))
        assertEquals(IMG, c.state.value.url)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun aCancelledSaveThatUnwindsLateDoesNotOverwriteTheNextOne() = runTest {
        val gateA = CompletableDeferred<Unit>()
        val gateB = CompletableDeferred<Unit>()
        var starts = 0
        val body = { FakeBody(ByteArray(40), "image/png", beforeRead = { if (starts == 1) gateA.await() else gateB.await() }) }
        val fetcher = object : MediaFetcher {
            override suspend fun <T> open(url: String, block: suspend (MediaBody) -> T): T {
                starts++
                return block(body())
            }
        }
        val c = MediaSaveController(MediaSaver(fetcher, FakeGallery(), imageMaxBytes = 1000, videoMaxBytes = 5000), this)
        c.start(IMG, MediaKind.Image)
        advanceUntilIdle()
        c.cancel()
        val second = "https://cdn.hejto.pl/second.png"
        c.start(second, MediaKind.Image)
        advanceUntilIdle()
        assertEquals(second, c.state.value.url)
        assertIs<MediaSaveState.Saving>(c.state.value)
        gateB.complete(Unit)
        advanceUntilIdle()
        assertIs<MediaSaveState.Saved>(c.state.value)
    }

    @Test
    fun cancelAndDismissScopedToAnotherAddressChangeNothing() = runTest(UnconfinedTestDispatcher()) {
        val gate = CompletableDeferred<Unit>()
        val c = controller(this, FakeFetcher(FakeBody(ByteArray(40), "image/png", beforeRead = { gate.await() })))
        c.start(IMG, MediaKind.Image)
        c.cancel("https://cdn.hejto.pl/else.png")
        assertIs<MediaSaveState.Saving>(c.state.value)
        c.cancel(IMG)
        assertEquals(MediaSaveState.Idle, c.state.value)
    }

    @Test
    fun closingAViewerDoesNotCancelASaveItDidNotStartOrOneOfAnotherPicture() {
        val running = MediaSaveState.Saving(IMG, 1, 10)
        assertEquals(false, shouldCancelOnClose(running, startedHere = false) { it == IMG })
        assertEquals(false, shouldCancelOnClose(running, startedHere = true) { it == "https://cdn.hejto.pl/else.png" })
        assertEquals(true, shouldCancelOnClose(running, startedHere = true) { it == IMG })
        assertEquals(false, shouldCancelOnClose(MediaSaveState.Saved(IMG, "u", "image/png"), startedHere = true) { it == IMG })
    }

    @Test
    fun anUnexpectedExceptionIsAFailureNotACrash() = runTest(UnconfinedTestDispatcher()) {
        val body = FakeBody(ByteArray(40), "image/png", failAfter = 4, failWith = IllegalStateException("boom"))
        val c = controller(this, FakeFetcher(body))
        c.start(IMG, MediaKind.Image)
        advanceUntilIdle()
        assertEquals(MediaSaveState.Failed(IMG, SaveFailure.Storage), c.state.value)
    }
}
