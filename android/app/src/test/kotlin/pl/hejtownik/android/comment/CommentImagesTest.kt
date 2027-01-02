package pl.hejtownik.android.comment

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.editor.InMemoryDraftPersistence
import pl.hejtownik.android.editor.commentDraftKey
import pl.hejtownik.android.feed.testPost
import pl.hejtownik.android.interact.FakeWriteRepository
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.PickedImage
import pl.hejtownik.android.newpost.PickedImageReader
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.UploadedImage
import pl.hejtownik.core.repo.UploadTarget
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class ScriptedReader : PickedImageReader {
    val answers = mutableMapOf<String, ImageReadResult>()
    val reads = mutableListOf<String>()

    override suspend fun read(uri: String): ImageReadResult {
        reads += uri
        return answers[uri] ?: ImageReadResult.Ok(PickedImage(ByteArray(3), "a.jpg", "image/jpeg"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommentImagesTest {
    private val dispatcher = StandardTestDispatcher()
    private val slug = "ala-ma-kota"
    private val repo = FakeWriteRepository()
    private val reader = ScriptedReader()
    private val store = InMemoryDraftPersistence()
    private var logins = 0
    private val requireLogin: () -> Unit = { logins++ }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private suspend fun viewModel(handle: SavedStateHandle = SavedStateHandle()): CommentComposerViewModel {
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        harness.store.seed(testPost(slug, commentsEnabled = true), since = harness.store.stamp())
        return CommentComposerViewModel(slug, repo, session, harness.interactions, handle, persist = store, reader = reader)
    }

    private val CommentComposerViewModel.current get() = state.value
    private fun uri(n: Int) = "content://media/picker/$n"

    @Test
    fun picturesAreAttachedOnceAndOnlyUpToTheLimit() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.addImages(listOf(uri(1), uri(1), "file:///sdcard/x.jpg", "https://evil/x.png", uri(2)))
        assertEquals(listOf(uri(1), uri(2)), vm.current.images.map { it.uri })
        vm.addImages(listOf(uri(3), uri(4), uri(5)))
        assertEquals(CommentComposerViewModel.MAX_IMAGES, vm.current.images.size)
        assertFalse(vm.current.canAttachMore)
        assertTrue(reader.reads.isEmpty(), "nothing is read before the send")
    }

    @Test
    fun aPictureAloneIsEnoughToSendAndRemovingItTakesThatBack() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        assertFalse(vm.current.canSend)
        vm.addImages(listOf(uri(1)))
        assertTrue(vm.current.canSend)
        vm.removeImage(vm.current.images.single().id)
        assertFalse(vm.current.canSend)
    }

    @Test
    fun sendingUploadsAsCommentTargetInOrderAndPostsTheUuidsWithTheText() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u1"))
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u2"))
        vm.onDraftChange("ładne")
        vm.reply("c1", "jan", requireLogin)
        vm.addImages(listOf(uri(1), uri(2)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf(UploadTarget.Comment, UploadTarget.Comment), repo.uploadCalls.map { it.target })
        assertEquals(listOf(FakeWriteRepository.CommentCall(slug, "ładne", "c1", listOf("u1", "u2"))), repo.commentCalls)
        assertTrue(vm.current.images.isEmpty())
        assertEquals("", vm.current.draft)
        assertNull(store.load(commentDraftKey(slug)))
    }

    @Test
    fun aPictureOnlyCommentIsSentWithEmptyText() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u1"))
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf(FakeWriteRepository.CommentCall(slug, "", null, listOf("u1"))), repo.commentCalls)
    }

    @Test
    fun aFailedUploadKeepsTextAndPicturesPostsNothingAndTheRetryDoesNotUploadTwice() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u1"))
        repo.uploadScript += ApiResult.Err(ApiError.Network(RuntimeException("x")))
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u2"))
        vm.onDraftChange("tekst")
        vm.addImages(listOf(uri(1), uri(2)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertTrue(repo.commentCalls.isEmpty())
        assertEquals("tekst", vm.current.draft)
        assertFalse(vm.current.sending)
        assertEquals(CommentImageProblem.Upload(UploadFailure.Network), vm.current.imageProblem)
        assertEquals(AttachmentStatus.Uploaded("u1"), vm.current.images[0].status)
        assertEquals(AttachmentStatus.Failed(UploadFailure.Network), vm.current.images[1].status)
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(3, repo.uploadCalls.size, "u1 is not uploaded again")
        assertEquals(listOf("u1", "u2"), repo.commentCalls.single().imageUuids)
    }

    @Test
    fun aLostConnectionAfterTheUploadsKeepsThePicturesUploadedSoTheNextSendDoesNotUploadAgain() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u1"))
        repo.results["createComment"] = ApiResult.Err(ApiError.Network(RuntimeException("x")))
        vm.onDraftChange("tekst")
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(1, vm.current.images.size)
        assertEquals("tekst", vm.current.draft)
        repo.results.clear()
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(1, repo.uploadCalls.size)
        assertEquals(2, repo.commentCalls.size)
        assertTrue(vm.current.images.isEmpty())
    }

    @Test
    fun aServerRefusalOfAPictureOnlyCommentIsShownWithItsReasonAndKeepsEverythingForRetry() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u1"))
        repo.results["createComment"] = ApiResult.Err(ApiError.Validation("content: ta wartość nie powinna być pusta\u0007", mapOf("content" to listOf("pusta"))))
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        val problem = assertIs<CommentImageProblem.TextRequired>(vm.current.imageProblem)
        assertEquals("content: ta wartość nie powinna być pusta", problem.detail, "cleaned of control characters")
        assertEquals(1, vm.current.images.size)
        assertEquals(AttachmentStatus.Uploaded("u1"), vm.current.images.single().status)
        assertFalse(vm.current.sending)

        repo.results.clear()
        vm.onDraftChange("opis")
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(1, repo.uploadCalls.size)
        assertEquals(FakeWriteRepository.CommentCall(slug, "opis", null, listOf("u1")), repo.commentCalls.last())
        assertTrue(vm.current.images.isEmpty())
    }

    @Test
    fun aPictureOnlyReplyToAReplyCarriesNoMentionAndTheRefusalIsShownAsMissingText() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.reply("r1", "kasia", requireLogin, depth = 1, threadRootId = "top")
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "u1"))
        repo.results["createComment"] = ApiResult.Err(ApiError.Validation("pusta"))
        vm.addImages(listOf(uri(1)))
        assertTrue(vm.current.canSend)
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(FakeWriteRepository.CommentCall(slug, "", "top", listOf("u1")), repo.commentCalls.single())
        assertIs<CommentImageProblem.TextRequired>(vm.current.imageProblem)
        assertEquals(ReplyTarget("r1", "kasia", parentId = "top", mention = true), vm.current.replyTo, "the reply target is kept for the retry")
    }

    @Test
    fun aRefusedEditWithoutTextShowsTheReasonAndKeepsThePictures() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "", null, listOf("k1"), requireLogin)
        repo.results["editComment"] = ApiResult.Err(ApiError.Validation("pusty"))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertIs<CommentImageProblem.TextRequired>(vm.current.imageProblem)
        assertEquals(listOf("k1"), vm.current.keptImages.map { it.uuid })
        assertTrue(vm.current.editing != null)
    }

    @Test
    fun unsupportedKindsAreRefusedBeforeAnyUpload() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        for (mime in listOf("image/heic", "image/heif", "image/avif", "image/svg+xml", "image/bmp", "image/tiff")) {
            reader.answers[uri(1)] = ImageReadResult.Ok(PickedImage(ByteArray(3), "a", mime))
            vm.addImages(listOf(uri(1)))
            vm.send(requireLogin)
            advanceUntilIdle()
            assertEquals(CommentImageProblem.UnsupportedType, vm.current.imageProblem, mime)
            vm.removeImage(vm.current.images.single().id)
        }
        assertTrue(repo.uploadCalls.isEmpty())
        assertTrue(repo.commentCalls.isEmpty())
    }

    @Test
    fun jpegPngWebpAndGifAreAccepted() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        for ((i, mime) in listOf("image/jpeg", "image/png", "image/webp", "image/gif").withIndex()) reader.answers[uri(i)] = ImageReadResult.Ok(PickedImage(ByteArray(3), "a", mime))
        vm.addImages(listOf(uri(0), uri(1), uri(2)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(3, repo.uploadCalls.size)
        vm.addImages(listOf(uri(3)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals("image/gif", repo.uploadCalls.last().mime)
        assertEquals(2, repo.commentCalls.size)
    }

    @Test
    fun anUnreadableOrTooLargePictureStopsTheSendWithItsReason() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        reader.answers[uri(1)] = ImageReadResult.TooLarge
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(CommentImageProblem.Upload(UploadFailure.TooLarge), vm.current.imageProblem)
        reader.answers[uri(1)] = ImageReadResult.Unreadable
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(CommentImageProblem.Upload(UploadFailure.Unreadable), vm.current.imageProblem)
        assertTrue(repo.uploadCalls.isEmpty() && repo.commentCalls.isEmpty())
    }

    @Test
    fun aRefusedUploadIsReportedAndABlankUuidIsUnconfirmed() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Err(ApiError.Validation("nope"))
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(CommentImageProblem.Upload(UploadFailure.Rejected), vm.current.imageProblem)
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = ""))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(CommentImageProblem.Upload(UploadFailure.Unconfirmed), vm.current.imageProblem)
        assertTrue(repo.commentCalls.isEmpty())
    }

    @Test
    fun aSessionThatEndedDuringTheUploadGoesToTheLoginWithEverythingKept() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Err(ApiError.Unauthorized)
        vm.onDraftChange("tekst")
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals("tekst", vm.current.draft)
        assertEquals(1, vm.current.images.size)
        assertFalse(vm.current.sending)
    }

    @Test
    fun theBarIsLockedWhileUploading() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadGate = CompletableDeferred()
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        runCurrent()
        assertTrue(vm.current.sending)
        vm.addImages(listOf(uri(2)))
        vm.removeImage(vm.current.images.single().id)
        assertEquals(1, vm.current.images.size)
        repo.uploadGate!!.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun aPictureChosenDuringAFailedSendIsAttachedWhenTheBarIsFreeAgain() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadScript += ApiResult.Err(ApiError.Server(503))
        repo.uploadGate = CompletableDeferred()
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        runCurrent()
        assertTrue(vm.current.sending)
        vm.addImages(listOf(uri(2)))
        repo.uploadGate!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.current.sending)
        assertEquals(listOf(uri(1), uri(2)), vm.current.images.map { it.uri })
    }

    @Test
    fun aPictureChosenDuringASuccessfulSendIsKeptForTheNextComment() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        repo.uploadGate = CompletableDeferred()
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        runCurrent()
        vm.addImages(listOf(uri(2)))
        repo.uploadGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("uploaded"), repo.commentCalls.single().imageUuids, "the late picture is not part of the comment that went out")
        assertEquals(listOf(uri(2)), vm.current.images.map { it.uri })
    }

    @Test
    fun picturesAreNeverInTheSavedStateTheDraftStoreOrTheStateText() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        advanceUntilIdle()
        vm.onDraftChange("tekst")
        vm.addImages(listOf(uri(1)))
        assertTrue(handle.keys().none { handle.get<Any?>(it).toString().contains("content://") })
        assertEquals("tekst", store.load(commentDraftKey(slug)))
        assertFalse(vm.current.toString().contains("content://"))
        assertFalse(vm.current.toString().contains("tekst"))

        val reopened = viewModel(SavedStateHandle())
        assertEquals("tekst", reopened.current.draft)
        assertTrue(reopened.current.images.isEmpty())
    }



    @Test
    fun editingKeepsTheCommentsPicturesAndCanAddAndRemove() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", "p1", listOf("k1", "k2"), requireLogin, keptImages = listOf(KeptImage("k1", "https://x/1"), KeptImage("k2", null)))
        assertEquals(listOf("k1", "k2"), vm.current.keptImages.map { it.uuid })
        vm.removeKeptImage("k1")
        repo.uploadScript += ApiResult.Ok(UploadedImage(uuid = "n1"))
        vm.addImages(listOf(uri(1)))
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.editCalls.single()
        assertEquals(listOf("k2", "n1"), call.imageUuids)
        assertEquals("p1", call.parent)
        assertTrue(call.replaceImages)
        assertTrue(vm.current.editing == null && vm.current.images.isEmpty() && vm.current.keptImages.isEmpty())
    }

    @Test
    fun removingEveryPictureOfAnEditedCommentSendsAnEmptyList() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", null, listOf("k1"), requireLogin)
        vm.removeKeptImage("k1")
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.editCalls.single()
        assertEquals(emptyList(), call.imageUuids)
        assertTrue(call.replaceImages)
    }

    @Test
    fun anEditOfATextOnlyCommentDoesNotTouchPictures() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", null, emptyList(), requireLogin)
        vm.send(requireLogin)
        advanceUntilIdle()
        assertFalse(repo.editCalls.single().replaceImages)
    }

    @Test
    fun editLimitCountsKeptAndNewPicturesTogether() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "t", null, listOf("k1", "k2"), requireLogin)
        vm.addImages(listOf(uri(1), uri(2), uri(3)))
        assertEquals(CommentComposerViewModel.MAX_IMAGES, vm.current.imageCount)
    }

    @Test
    fun cancellingAnEditBringsBackTheNewCommentsDraftAndPictures() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.onDraftChange("nowy")
        vm.addImages(listOf(uri(1)))
        vm.startEdit("c9", "stary", null, listOf("k1"), requireLogin)
        assertTrue(vm.current.images.isEmpty())
        vm.addImages(listOf(uri(2)))
        vm.cancelEdit()
        assertEquals("nowy", vm.current.draft)
        assertEquals(listOf(uri(1)), vm.current.images.map { it.uri })
        assertTrue(vm.current.keptImages.isEmpty())
    }



    private val five = listOf("k1", "k2", "k3", "k4", "k5")

    @Test
    fun aTextOnlyEditOfACommentWithFivePicturesSendsAllFiveBack() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", null, five, requireLogin)
        assertEquals(five, vm.current.keptImages.map { it.uuid }, "never truncated")
        vm.onDraftChange("poprawiony")
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.editCalls.single()
        assertEquals(five, call.imageUuids)
        assertTrue(call.replaceImages, "the whole list goes out, so the server cannot drop a picture the person never removed")
    }

    @Test
    fun aTextOnlyEditOfACommentWithOnePictureSendsThatPictureBack() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", "p1", listOf("k1"), requireLogin)
        vm.onDraftChange("poprawiony")
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.editCalls.single()
        assertEquals("poprawiony", call.content)
        assertEquals(listOf("k1"), call.imageUuids)
        assertTrue(call.replaceImages)
    }

    @Test
    fun removingOneOfFivePicturesSendsTheOtherFourAndTheCapOnlyStopsAdding() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", null, five, requireLogin)
        assertFalse(vm.current.canAttachMore)
        vm.addImages(listOf(uri(1)))
        assertTrue(vm.current.images.isEmpty(), "no room beyond what the comment has")
        vm.removeKeptImage("k4")
        assertTrue(vm.current.canAttachMore)
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.editCalls.single()
        assertEquals(listOf("k1", "k2", "k3", "k5"), call.imageUuids)
        assertTrue(call.replaceImages)
    }

    @Test
    fun aPictureOnlyCommentEditedWithoutTouchingThePicturesStillSendsThem() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "", null, listOf("k1"), requireLogin)
        vm.send(requireLogin)
        advanceUntilIdle()
        assertEquals(listOf("k1"), repo.editCalls.single().imageUuids)
    }

    @Test
    fun whenAPictureHasNoUuidTheEditNeverTouchesPicturesAndAddsNone() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.startEdit("c9", "tekst", null, listOf("k1"), requireLogin, imagesUnknown = true)
        assertTrue(vm.current.keptImages.isEmpty())
        assertFalse(vm.current.canAttachMore)
        vm.addImages(listOf(uri(1)))
        assertTrue(vm.current.images.isEmpty())
        vm.onDraftChange("inny tekst")
        vm.send(requireLogin)
        advanceUntilIdle()
        val call = repo.editCalls.single()
        assertEquals(emptyList(), call.imageUuids)
        assertFalse(call.replaceImages)
    }

    @Test
    fun endingTheSessionDropsPicturesKeptUuidsAndTheEdit() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        val harness = InteractionHarness(dispatcher, repo, session)
        harness.store.seed(testPost(slug, commentsEnabled = true), since = harness.store.stamp())
        val vm = CommentComposerViewModel(slug, repo, session, harness.interactions, SavedStateHandle(), persist = store, reader = reader)
        advanceUntilIdle()
        vm.onDraftChange("nowy")
        vm.addImages(listOf(uri(1)))
        vm.startEdit("c9", "cudzy edit", null, listOf("k1"), requireLogin)
        vm.addImages(listOf(uri(2)))
        session.logout()
        advanceUntilIdle()
        val state = vm.current
        assertTrue(state.images.isEmpty() && state.keptImages.isEmpty())
        assertNull(state.editing)
        assertNull(state.imageProblem)
        assertEquals("", state.draft, "the edited text of the other account is gone")
        assertEquals(ComposerMode.LoginRequired, state.mode)

        vm.cancelEdit()
        assertTrue(vm.current.images.isEmpty())
    }

    @Test
    fun noStateTextShowsAnAddressOrAnUuid() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()
        vm.addImages(listOf(uri(1)))
        assertFalse(vm.current.images.single().toString().contains("content://"))
        val target = EditTarget("c9", "p", listOf("secret-uuid"))
        assertFalse(target.toString().contains("secret-uuid"))
        assertFalse(CommentEditDraft("c9", "t", null, listOf("secret-uuid"), pl.hejtownik.core.repo.EditableText.of("t")).toString().contains("secret-uuid"))
    }
}
