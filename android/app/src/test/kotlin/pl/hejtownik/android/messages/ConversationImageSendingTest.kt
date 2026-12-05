package pl.hejtownik.android.messages

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ImageReadResult
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.model.MessagingAccess
import pl.hejtownik.core.repo.MessagingProblem
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConversationImageSendingTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val clock = TestClock()
    private val repo = FakeConversationRepository(clock)
    private val reader = ScriptedImageReader()
    private val uploader = ScriptedImageUploader()
    private val snack = SnackbarController()
    private val uuid = "conv-1"
    private val access = MessagingAccessStore(clock).apply {
        bind("kasia")
        set("kasia", MessagingAccess.Verified)
    }

    private fun picture(n: Int) = "content://picker/$n"

    private suspend fun TestScope.opened(session: pl.hejtownik.core.auth.SessionManager? = null): ConversationViewModel {
        repo.active += conversation(uuid)
        repo.threads[uuid] = mutableListOf(message("m1"))
        val vm = ConversationViewModel(
            uuid = uuid,
            conversations = repo,
            sessionManager = session ?: loggedInSession(dispatcher),
            viewer = ViewerStore().apply { set("kasia") },
            blocked = BlockedUsersStore(),
            accessStore = access,
            unreadMessages = UnreadMessagesStore(),
            users = FakeUserRepository(),
            runner = InteractionRunner(isLoggedIn = { true }, scope = CoroutineScope(dispatcher + SupervisorJob()), messages = snack),
            messages = snack,
            strings = TestMessageStrings,
            reader = reader,
            uploader = uploader,
            clock = clock,
            zone = { ZoneId.of("Europe/Warsaw") },
            uptimeMillis = { dispatcher.scheduler.currentTime },
            seen = MessageSeen(MemoryMessagingState(MessagingState(account = "kasia"))),
            drafts = DraftStore(),
        )
        advanceUntilIdle()
        return vm
    }

    private val ConversationViewModel.current get() = state.value
    private fun ConversationViewModel.bubbles() = current.items.filterIsInstance<BubbleItem>()

    @Test
    fun onlyPickerAddressesAreAttachedEachOnceUpToTheCap() = runTest(dispatcher) {
        val vm = opened()

        vm.addImages(listOf(picture(1), picture(1), "https://evil/x.jpg", "/sdcard/x.jpg", picture(2)))
        assertEquals(listOf(picture(1), picture(2)), vm.current.images.map { it.uri })

        vm.addImages((3..9).map(::picture))
        assertEquals(4, vm.current.images.size, "at most four pictures in one message")
        assertFalse(vm.current.canAttachMore)
        assertEquals(emptyList(), reader.reads, "nothing is read before the send")
    }

    @Test
    fun aPictureCanBeRemovedAndEmptyTextWithAPictureCanBeSent() = runTest(dispatcher) {
        val vm = opened()
        assertFalse(vm.current.canSend)

        vm.addImages(listOf(picture(1), picture(2)))
        assertTrue(vm.current.canSend, "a picture alone is a message")
        vm.removeImage(vm.current.images.first().id)

        assertEquals(listOf(picture(2)), vm.current.images.map { it.uri })
    }

    @Test
    fun theSendUploadsInOrderThenPostsTheTextWithThePictureIds() = runTest(dispatcher) {
        val vm = opened()
        vm.setDraft("  zobacz  ")
        vm.addImages(listOf(picture(1), picture(2)))
        uploader.gate = CompletableDeferred()

        vm.send()
        runCurrent()

        assertTrue(vm.current.sending)
        assertEquals(emptyList(), vm.current.images, "the pictures moved into the pending bubble")
        assertEquals("", vm.current.draft)
        val pendingBubble = vm.bubbles().last()
        assertEquals(listOf(picture(1), picture(2)), pendingBubble.attachments.map { it.localUri }, "the bubble shows the pictures at once")
        assertEquals(BubbleState.Sending, pendingBubble.state)

        uploader.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("1.jpg", "2.jpg"), uploader.uploads)
        assertEquals(listOf("zobacz"), repo.sentTexts)
        assertEquals(listOf(listOf("up-1", "up-2")), repo.sentAttachments)
        assertFalse(vm.current.sending)
        assertEquals(listOf("m1", "sent-1"), vm.bubbles().map { it.key }, "the pending bubble was replaced by the server's copy")
        assertEquals(2, vm.bubbles().last().attachments.size)
    }

    @Test
    fun anImageOnlyMessageIsSentWithEmptyText() = runTest(dispatcher) {
        val vm = opened()
        vm.addImages(listOf(picture(1)))

        vm.send()
        advanceUntilIdle()

        assertEquals(listOf(""), repo.sentTexts)
        assertEquals(listOf(listOf("up-1")), repo.sentAttachments)
    }

    @Test
    fun aPictureOfMineIsDrawnFromTheSizesItsUploadReturned() = runTest(dispatcher) {
        val vm = opened()
        uploader.urls = mapOf("250x250" to "https://cdn.hejto.pl/a-250.jpg", "1200x900" to "https://cdn.hejto.pl/a-1200.jpg")
        vm.addImages(listOf(picture(1)))

        vm.send()
        advanceUntilIdle()

        val shown = vm.bubbles().last().attachments.single()
        assertEquals("https://cdn.hejto.pl/a-1200.jpg", shown.url)
        assertEquals("https://cdn.hejto.pl/a-1200.jpg", shown.fullUrl)
        assertNull(shown.localUri)
    }

    @Test
    fun aFailedUploadMidwayPutsTheTextAndThePicturesBackAndPostsNothing() = runTest(dispatcher) {
        val vm = opened()
        uploader.failures[2] = ApiError.Network(RuntimeException("down"))
        vm.setDraft("tekst")
        vm.addImages(listOf(picture(1), picture(2), picture(3)))

        vm.send()
        advanceUntilIdle()

        assertEquals(emptyList(), repo.sentTexts, "no message is posted when a picture did not go up")
        assertEquals("tekst", vm.current.draft)
        assertEquals(UploadFailure.Network, vm.current.uploadFailure)
        assertEquals(listOf("m1"), vm.bubbles().map { it.key }, "nothing pending is left behind")
        val statuses = vm.current.images.map { it.status }
        assertEquals(AttachmentStatus.Uploaded("up-1"), statuses[0])
        assertEquals(AttachmentStatus.Failed(UploadFailure.Network), statuses[1])
        assertEquals(AttachmentStatus.Idle, statuses[2])
        assertFalse(vm.current.sending)
    }

    @Test
    fun aRetryUploadsOnlyWhatIsMissingAndNeverPostsTwice() = runTest(dispatcher) {
        val vm = opened()
        uploader.failures[2] = ApiError.Server(503)
        vm.setDraft("tekst")
        vm.addImages(listOf(picture(1), picture(2)))
        vm.send()
        advanceUntilIdle()

        vm.send()
        advanceUntilIdle()

        assertEquals(listOf("1.jpg", "2.jpg", "2.jpg"), uploader.uploads, "the first picture is not uploaded again")
        assertEquals(listOf("tekst"), repo.sentTexts, "one message")
        assertEquals(listOf(listOf("up-1", "up-3")), repo.sentAttachments)
        assertNull(vm.current.uploadFailure)
        assertEquals(listOf("m1", "sent-1"), vm.bubbles().map { it.key })
    }

    @Test
    fun anUnreadableOrTooLargePictureStopsTheSendWithItsReason() = runTest(dispatcher) {
        val vm = opened()
        reader.answers[picture(1)] = ImageReadResult.Unreadable
        vm.addImages(listOf(picture(1)))
        vm.send()
        advanceUntilIdle()
        assertEquals(UploadFailure.Unreadable, vm.current.uploadFailure)
        assertEquals(emptyList(), uploader.uploads)

        reader.answers[picture(1)] = ImageReadResult.TooLarge
        vm.send()
        advanceUntilIdle()
        assertEquals(UploadFailure.TooLarge, vm.current.uploadFailure)
        assertEquals(emptyList(), repo.sentTexts)
    }

    @Test
    fun aRefusedPostPutsThePicturesBackWithTheirIdsSoARetryUploadsNothing() = runTest(dispatcher) {
        val vm = opened()
        repo.sendFailure = ApiError.Forbidden
        vm.addImages(listOf(picture(1)))
        vm.send()
        advanceUntilIdle()
        assertEquals(MessagingProblem.NotAllowed, vm.current.sendProblem)
        assertEquals(AttachmentStatus.Uploaded("up-1"), vm.current.images.single().status)

        repo.sendFailure = null
        vm.send()
        advanceUntilIdle()

        assertEquals(listOf("1.jpg"), uploader.uploads)
        assertEquals(listOf(listOf("up-1"), listOf("up-1")), repo.sentAttachments)
    }

    @Test
    fun withTheComposerBusyAFailedUploadWaitsAsAFailedBubbleWhoseRetryContinues() = runTest(dispatcher) {
        val vm = opened()
        uploader.failures[1] = ApiError.Network(RuntimeException("down"))
        vm.addImages(listOf(picture(1)))
        uploader.gate = CompletableDeferred()
        vm.send()
        runCurrent()
        vm.setDraft("nowy tekst")
        uploader.gate!!.complete(Unit)
        advanceUntilIdle()

        val failed = vm.bubbles().last()
        assertEquals(BubbleState.Failed(MessagingProblem.Offline, UploadFailure.Network), failed.state)
        assertEquals("nowy tekst", vm.current.draft, "the new draft is untouched")

        vm.retry(failed.key.removePrefix("pending:"))
        advanceUntilIdle()

        assertEquals(listOf(listOf("up-2")), repo.sentAttachments)
        assertEquals(listOf("m1", "sent-1"), vm.bubbles().map { it.key })
    }

    @Test
    fun anUnknownOutcomeIsReconciledByTextAndPictureCountBeforeASecondPost() = runTest(dispatcher) {
        val vm = opened()
        repo.sendFailure = ApiError.Network(RuntimeException("reset"))
        repo.storeEvenWhenSendFails = true
        vm.addImages(listOf(picture(1)))
        vm.send()
        advanceUntilIdle()
        val failed = vm.bubbles().last()
        assertEquals(BubbleState.Failed(MessagingProblem.Offline), failed.state)

        repo.sendFailure = null
        vm.retry(failed.key.removePrefix("pending:"))
        advanceUntilIdle()

        assertEquals(1, repo.sentAttachments.size, "the message that had arrived was not posted again")
        assertEquals(listOf("m1", "sent-1"), vm.bubbles().map { it.key })
    }

    @Test
    fun anOlderImageOnlyMessageOfMineIsNotTakenForTheOneThatFailedToArrive() = runTest(dispatcher) {
        val vm = opened()
        repo.threads.getValue(uuid).add(0, message("old", author = "kasia", content = "", createdAt = clock.now(), attachments = listOf(image("other-pic"))))
        repo.sendFailure = ApiError.Network(RuntimeException("reset"))
        vm.addImages(listOf(picture(1)))
        vm.send()
        advanceUntilIdle()
        val failed = vm.bubbles().last()

        repo.sendFailure = null
        vm.retry(failed.key.removePrefix("pending:"))
        advanceUntilIdle()

        assertEquals(2, repo.sentAttachments.size, "a message with other pictures is not proof that this one arrived")
        assertEquals(listOf("up-1"), repo.sentAttachments.last())
    }

    @Test
    fun endingTheScreenDuringAnUploadPostsNothingAndRestoresNothing() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        val vm = opened(session)
        uploader.gate = CompletableDeferred()
        vm.setDraft("tekst")
        vm.addImages(listOf(picture(1)))
        vm.send()
        runCurrent()

        session.logout()
        runCurrent()
        uploader.gate!!.complete(Unit)
        advanceUntilIdle()

        assertTrue(vm.current.finished)
        assertEquals(emptyList(), repo.sentTexts)
        assertEquals(emptyList(), vm.current.images)
        assertEquals("", vm.current.draft)
        assertEquals(emptyList(), vm.bubbles())
    }

    @Test
    fun removingAndAddingPicturesAfterAFailedUploadKeepsEveryStatusAndNumbersUnique() = runTest(dispatcher) {
        val vm = opened()
        uploader.failures[2] = ApiError.Server(500)
        vm.addImages(listOf(picture(1), picture(2), picture(3)))
        vm.send()
        advanceUntilIdle()
        assertEquals(UploadFailure.Server, vm.current.uploadFailure)

        vm.removeImage(vm.current.images[1].id)
        assertNull(vm.current.uploadFailure, "touching the pictures clears the old reason")
        vm.addImages(listOf(picture(4), picture(3)))

        assertEquals(listOf(picture(1), picture(3), picture(4)), vm.current.images.map { it.uri }, "a picture already attached is not added twice")
        assertEquals(AttachmentStatus.Uploaded("up-1"), vm.current.images[0].status)
        assertEquals(vm.current.images.size, vm.current.images.map { it.id }.toSet().size)

        vm.send()
        advanceUntilIdle()

        assertEquals(listOf("1.jpg", "2.jpg", "3.jpg", "4.jpg"), uploader.uploads, "only the pictures that were not up are uploaded")
        assertEquals(listOf(listOf("up-1", "up-3", "up-4")), repo.sentAttachments)
    }
}
