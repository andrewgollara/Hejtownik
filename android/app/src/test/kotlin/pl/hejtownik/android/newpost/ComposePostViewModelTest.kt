package pl.hejtownik.android.newpost

import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.NewPost
import pl.hejtownik.core.repo.UploadTarget
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeImageReader : PickedImageReader {
    val answers = mutableMapOf<String, ImageReadResult>()
    val reads = mutableListOf<String>()

    override suspend fun read(uri: String): ImageReadResult {
        reads += uri
        return answers[uri] ?: ImageReadResult.Ok(PickedImage(bytes = ByteArray(3), filename = "$uri.jpg", mime = "image/jpeg"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ComposePostViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val repo = FakeWriteRepository()
    private val reader = FakeImageReader()
    private var loginRequests = 0
    private val requireLogin: () -> Unit = { loginRequests++ }

    private class Fixture(val viewModel: ComposePostViewModel, val harness: InteractionHarness, val handle: SavedStateHandle)

    private val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link", "article"))

    private fun fixture(session: SessionManager, handle: SavedStateHandle = SavedStateHandle()): Fixture {
        val settings = InMemoryLocalSettings(LocalSettings(defaultCommunity = hydepark))
        val harness = InteractionHarness(dispatcher, repo, session)
        val viewModel = ComposePostViewModel(
            posts = repo,
            sessionManager = session,
            interactions = harness.interactions,
            reader = reader,
            savedState = handle,
            localSettings = settings,
        )
        return Fixture(viewModel, harness, handle)
    }

    private val ComposePostViewModel.current get() = state.value

    private fun uploaded(uuid: String) = ApiResult.Ok(UploadedImage(uuid = uuid))



    @Test
    fun startsEmptyAndCannotPublishYet() = runTest(dispatcher) {
        val state = fixture(loggedInSession(dispatcher)).viewModel.current
        assertEquals("", state.text)
        assertFalse(state.nsfw)
        assertEquals(emptyList(), state.images)
        assertFalse(state.canPublish)
        assertFalse(state.hasDraft)
        assertEquals(Phase.Editing, state.phase)
    }

    @Test
    fun theTextAndTheNsfwSwitchSurviveRotationProcessDeathAndTheLoginRoundTripButThePicturesDoNot() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val first = fixture(loggedInSession(dispatcher), handle).viewModel
        first.onTextChange("Mój wpis #kotlin")
        first.onNsfwChange(true)
        first.addImages(listOf("content://picker/1"))

        val reborn = fixture(loggedInSession(dispatcher), handle).viewModel
        assertEquals("Mój wpis #kotlin", reborn.current.text)
        assertTrue(reborn.current.nsfw)
        assertEquals(emptyList(), reborn.current.images, "a picked picture is a one-time grant of access: it is not saved")
    }

    @Test
    fun aHugeTextIsKeptWholeOnScreenButOnlyABoundedPartIsSaved() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val huge = "x".repeat(ComposePostViewModel.MAX_SAVED_TEXT * 2)
        fixture.viewModel.onTextChange(huge)
        assertEquals(huge.length, fixture.viewModel.current.text.length)
        assertEquals(ComposePostViewModel.MAX_SAVED_TEXT, fixture.handle.get<String>(ComposePostViewModel.KEY_TEXT)!!.length)
    }



    @Test
    fun atMostFourPicturesAreAttachedAndTheSamePictureTwiceOnlyOnce() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.addImages(listOf("content://picker/1", "content://picker/2", "content://picker/1"))
        assertEquals(listOf("content://picker/1", "content://picker/2"), viewModel.current.images.map { it.uri })
        viewModel.addImages((3..9).map { "content://picker/$it" })
        assertEquals(4, viewModel.current.images.size)
        assertEquals(listOf("content://picker/1", "content://picker/2", "content://picker/3", "content://picker/4"), viewModel.current.images.map { it.uri })
        assertFalse(viewModel.current.canAttachMore)
    }

    @Test
    fun aPictureCanBeRemovedAndTheSlotIsFreeAgain() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.addImages((1..4).map { "content://picker/$it" })
        val second = viewModel.current.images[1]
        viewModel.removeImage(second.id)
        assertEquals(3, viewModel.current.images.size)
        assertTrue(viewModel.current.canAttachMore)
        assertEquals(1, ComposePostViewModel.MAX_IMAGES - viewModel.current.images.size)
    }

    @Test
    fun somethingThatIsNotAContentUriIsNotAttached() = runTest(dispatcher) {

        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.addImages(listOf("file:///data/data/pl.hejtownik.app/secret", "https://example.com/a.jpg", "/sdcard/a.jpg", "content://picker/ok"))
        assertEquals(listOf("content://picker/ok"), viewModel.current.images.map { it.uri })
    }



    @Test
    fun blankTextCannotBePublishedEvenWithPictures() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.onTextChange("  \n ")
        assertFalse(viewModel.current.canPublish)
        assertTrue(viewModel.current.hasDraft, "there is still a picture to lose")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.postCalls)
        assertEquals(emptyList(), repo.uploadCalls)
    }

    @Test
    fun theTextHasALimitOfTheTrimmedLength() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.onTextChange("  " + "a".repeat(ComposePostViewModel.MAX_LENGTH) + " ")
        assertTrue(viewModel.current.canPublish)
        viewModel.onTextChange("a".repeat(ComposePostViewModel.MAX_LENGTH + 1))
        assertFalse(viewModel.current.canPublish)
        assertTrue(viewModel.current.budget.isOver)
    }



    @Test
    fun aTextPostIsSentTrimmedWithTheNsfwFlagThenTheScreenClosesAndTheFeedIsToldOnce() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        viewModel.onTextChange("  Cześć, to mój pierwszy wpis! #hejto \n")
        viewModel.onNsfwChange(true)
        val published = mutableListOf<Unit>()
        val listening = launch(Dispatchers.Unconfined) { fixture.harness.interactions.postPublished.collect { published += it } }
        viewModel.events.test {
            viewModel.publish(requireLogin)
            advanceUntilIdle()
            assertEquals(ComposePostEvent.Close, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        listening.cancel()
        assertEquals(
            listOf<NewPost>(NewPost.Discussion(community = "hydepark", content = "Cześć, to mój pierwszy wpis! #hejto", imageUuids = emptyList(), nsfw = true)),
            repo.postCalls,
        )
        assertEquals(1, published.size, "the feed is told once")
        assertNull(fixture.handle.get<String>(ComposePostViewModel.KEY_TEXT)?.takeIf { it.isNotEmpty() }, "a sent draft is gone")
        assertEquals(SnackbarText.PostPublished, fixture.harness.messages.current.value!!.text)
    }

    @Test
    fun picturesAreUploadedOneAfterTheOtherInOrderThenAttachedToThePost() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.uploadScript += uploaded("uuid-1")
        repo.uploadScript += uploaded("uuid-2")
        repo.uploadGate = CompletableDeferred()
        viewModel.onTextChange("Ze zdjęciami")
        viewModel.addImages(listOf("content://picker/1", "content://picker/2"))
        viewModel.publish(requireLogin)
        runCurrent()

        assertEquals(1, repo.uploadCalls.size)
        assertEquals(Phase.Publishing, viewModel.current.phase)
        assertEquals(listOf(AttachmentStatus.Uploading, AttachmentStatus.Idle), viewModel.current.images.map { it.status })
        repo.uploadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("content://picker/1", "content://picker/2"), reader.reads)
        assertEquals(listOf(UploadTarget.Post, UploadTarget.Post), repo.uploadCalls.map { it.target })
        assertEquals(listOf("image/jpeg", "image/jpeg"), repo.uploadCalls.map { it.mime })
        assertEquals(listOf("uuid-1", "uuid-2"), repo.postCalls.single().imageUuids)
    }

    @Test
    fun aPictureChosenWhilePublishingIsKeptAndAttachedWhenTheScreenIsBackToEditing() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.uploadScript += ApiResult.Err(ApiError.Server(503))
        repo.uploadGate = CompletableDeferred()
        viewModel.onTextChange("Ze zdjęciem")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        runCurrent()
        assertEquals(Phase.Publishing, viewModel.current.phase)
        viewModel.addImages(listOf("content://picker/2"))
        assertEquals(1, viewModel.current.images.size, "nothing changes under the request that is out")
        repo.uploadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertEquals(listOf("content://picker/1", "content://picker/2"), viewModel.current.images.map { it.uri })
        assertEquals(emptyList(), repo.postCalls)
    }

    @Test
    fun anUploadThatFailsStopsEverythingAndKeepsTheDraftAndTheUploadedPictures() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.uploadScript += uploaded("uuid-1")
        repo.uploadScript += ApiResult.Err(ApiError.Server(503))
        viewModel.onTextChange("Trzy zdjęcia")
        viewModel.addImages(listOf("content://picker/1", "content://picker/2", "content://picker/3"))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(2, repo.uploadCalls.size, "the third picture is not tried after the second failed")
        assertEquals(emptyList(), repo.postCalls)
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertEquals("Trzy zdjęcia", viewModel.current.text)
        assertEquals(
            listOf(AttachmentStatus.Uploaded("uuid-1"), AttachmentStatus.Failed(UploadFailure.Server), AttachmentStatus.Idle),
            viewModel.current.images.map { it.status },
        )
        assertEquals(PublishError.Image(number = 2, failure = UploadFailure.Server), viewModel.current.error)


        repo.uploadScript += uploaded("uuid-2")
        repo.uploadScript += uploaded("uuid-3")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(4, repo.uploadCalls.size)
        assertEquals(listOf("uuid-1", "uuid-2", "uuid-3"), repo.postCalls.single().imageUuids)
    }

    @Test
    fun anUploadWhoseAnswerCannotBeReadIsNotRetriedBehindThePersonsBack() = runTest(dispatcher) {

        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.defaultUpload = ApiResult.Err(ApiError.Decoding("/uploads", "no uuid"))
        viewModel.onTextChange("Zdjęcie")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, repo.uploadCalls.size)
        assertEquals(emptyList(), repo.postCalls)
        assertEquals(AttachmentStatus.Failed(UploadFailure.Unconfirmed), viewModel.current.images.single().status)
        assertEquals(PublishError.Image(number = 1, failure = UploadFailure.Unconfirmed), viewModel.current.error)
        assertEquals(1, repo.uploadCalls.size, "still one a moment later")
    }

    @Test
    fun aPictureThatCannotBeReadOrIsTooBigIsNeverSent() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        reader.answers["content://picker/1"] = ImageReadResult.Unreadable
        viewModel.onTextChange("Tekst")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.uploadCalls)
        assertEquals(PublishError.Image(1, UploadFailure.Unreadable), viewModel.current.error)

        reader.answers["content://picker/1"] = ImageReadResult.TooLarge
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(emptyList(), repo.uploadCalls)
        assertEquals(PublishError.Image(1, UploadFailure.TooLarge), viewModel.current.error)
    }

    @Test
    fun aSessionThatEndedDuringAnUploadGoesToTheLoginAndKeepsEverything() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.uploadScript += ApiResult.Err(ApiError.Unauthorized)
        viewModel.onTextChange("Nie zgubię tego")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertEquals("Nie zgubię tego", viewModel.current.text)
        assertNull(viewModel.current.error, "the login screen is the explanation")
    }

    @Test
    fun aSessionThatEndedAtThePostKeepsTheDraftAndTheUploadedPictures() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.Unauthorized)
        repo.uploadScript += uploaded("uuid-1")
        viewModel.onTextChange("Prawie gotowe")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals("Prawie gotowe", fixture.handle.get<String>(ComposePostViewModel.KEY_TEXT))
        assertEquals(AttachmentStatus.Uploaded("uuid-1"), viewModel.current.images.single().status)
        assertEquals(Phase.Editing, viewModel.current.phase)
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingIsSent() = runTest(dispatcher) {
        val viewModel = fixture(guestSession(dispatcher)).viewModel
        viewModel.onTextChange("Tekst")
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(1, loginRequests)
        assertEquals(emptyList(), repo.uploadCalls)
        assertEquals(emptyList(), repo.postCalls)
        assertEquals("Tekst", viewModel.current.text)
    }

    @Test
    fun theServersValidationMessageIsShownInlineBoundedAndWithoutControlCharacters() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        val bell = Char(7)
        val escape = Char(27)
        val nasty = "Za krótki wpis.\n$bell$escape[31mzłośliwe$escape[0m" + "x".repeat(2_000)
        repo.results["createPost"] = ApiResult.Err(ApiError.Validation(nasty))
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        val error = viewModel.current.error
        assertIs<PublishError.Rejected>(error)
        assertTrue(error.detail.length <= PublishError.MAX_DETAIL_LENGTH + 1, "bounded: ${error.detail.length}")
        assertTrue(error.detail.startsWith("Za krótki wpis."))
        assertTrue(error.detail.none { it.isISOControl() }, "no control characters reach the screen")
        assertEquals("Hej", viewModel.current.text)
        assertEquals(Phase.Editing, viewModel.current.phase)
        assertNull(fixture.harness.messages.current.value, "the message is inline, not a snackbar")
    }

    @Test
    fun otherFailuresAreShownInlineToo() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.Network(IOException("offline")))
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Failed(FailureReason.Network), viewModel.current.error)
        assertEquals("Hej", viewModel.current.text)

        repo.results.clear()
        viewModel.publish(requireLogin)
        runCurrent()
        advanceUntilIdle()
        assertEquals(2, repo.postCalls.size)
    }

    @Test
    fun anAnswerSayingAlreadyDoneIsNotASuccessForANewPost() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.Conflict)
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertEquals(PublishError.Failed(FailureReason.Other), viewModel.current.error)
        assertEquals("Hej", viewModel.current.text)
    }

    @Test
    fun whilePublishingNothingCanBeEditedOrSentTwiceOrClosed() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.gates["createPost"] = CompletableDeferred()
        viewModel.onTextChange("Raz")
        viewModel.publish(requireLogin)
        runCurrent()
        assertEquals(Phase.Publishing, viewModel.current.phase)
        viewModel.onTextChange("Dwa")
        viewModel.onNsfwChange(true)
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.publish(requireLogin)
        viewModel.requestClose()
        runCurrent()
        assertEquals("Raz", viewModel.current.text)
        assertFalse(viewModel.current.nsfw)
        assertEquals(emptyList(), viewModel.current.images)
        assertFalse(viewModel.current.confirmingDiscard)
        assertEquals(1, repo.postCalls.size)
        repo.gates["createPost"]!!.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun theErrorGoesAwayWhenThePersonChangesTheText() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        repo.results["createPost"] = ApiResult.Err(ApiError.Validation("zły"))
        viewModel.onTextChange("Hej")
        viewModel.publish(requireLogin)
        advanceUntilIdle()
        assertTrue(viewModel.current.error != null)
        viewModel.onTextChange("Hej!")
        assertNull(viewModel.current.error)
    }



    @Test
    fun leavingWithNothingWrittenClosesAtOnce() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.events.test {
            viewModel.requestClose()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertFalse(viewModel.current.confirmingDiscard)
    }

    @Test
    fun leavingWithADraftAsksFirstAndKeepEditingBringsItBack() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        viewModel.onTextChange("Rozpoczęty wpis")
        viewModel.events.test {
            viewModel.requestClose()
            assertTrue(viewModel.current.confirmingDiscard)
            expectNoEvents()
            viewModel.keepEditing()
            assertFalse(viewModel.current.confirmingDiscard)
            assertEquals("Rozpoczęty wpis", viewModel.current.text)
            expectNoEvents()
        }
    }

    @Test
    fun discardingEmptiesTheSavedDraftAndCloses() = runTest(dispatcher) {
        val fixture = fixture(loggedInSession(dispatcher))
        val viewModel = fixture.viewModel
        viewModel.onTextChange("Do kosza")
        viewModel.onNsfwChange(true)
        viewModel.requestClose()
        viewModel.events.test {
            viewModel.discard()
            assertEquals(ComposePostEvent.Close, awaitItem())
        }
        assertNull(fixture.handle.get<String>(ComposePostViewModel.KEY_TEXT)?.takeIf { it.isNotEmpty() })
        assertNull(fixture.handle.get<Boolean>(ComposePostViewModel.KEY_NSFW)?.takeIf { it })
        assertEquals("", viewModel.current.text)
        assertFalse(viewModel.current.confirmingDiscard)
    }

    @Test
    fun aPictureAloneCountsAsADraftWorthAsking() = runTest(dispatcher) {
        val viewModel = fixture(loggedInSession(dispatcher)).viewModel
        viewModel.addImages(listOf("content://picker/1"))
        viewModel.requestClose()
        assertTrue(viewModel.current.confirmingDiscard)
    }
}
