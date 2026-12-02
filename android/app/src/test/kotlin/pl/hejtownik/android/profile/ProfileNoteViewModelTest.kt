package pl.hejtownik.android.profile

import pl.hejtownik.android.account.ViewerStore

import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FakePostRepository
import pl.hejtownik.android.feed.TestFeedStrings
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.InteractionHarness
import pl.hejtownik.android.interact.InteractionRunner
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.repo.USER_NOTE_MAX_LENGTH
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileNoteViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val appScope = CoroutineScope(dispatcher + SupervisorJob())
    private val posts = FakePostRepository()
    private val users = FakeUserRepository()
    private val viewer = ViewerStore()
    private val blocked = BlockedUsersStore()
    private var logins = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        appScope.cancel()
    }

    private fun viewModel(target: ProfileTarget, session: SessionManager): ProfileViewModel {
        val harness = InteractionHarness(dispatcher, posts, session)
        return ProfileViewModel(
            target = target,
            users = users,
            posts = posts,
            sessionManager = session,
            viewer = viewer,
            interactions = harness.interactions,
            runner = InteractionRunner({ session.state.value is SessionState.LoggedIn }, appScope, harness.messages),
            messages = harness.messages,
            strings = TestFeedStrings,
            savedState = SavedStateHandle(),
            clock = object : Clock {
                override fun now(): Instant = TestNow
            },
            zone = { ZoneId.of("Europe/Warsaw") },
            blocked = blocked,
        )
    }

    private val ProfileViewModel.current get() = state.value

    private fun ProfileViewModel.note(): String? = (current.header as ProfileHeaderState.Content).profile.note

    private suspend fun TestScope.openProfile(note: String? = "poznany na zlocie", isBlocked: Boolean = false): ProfileViewModel {
        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = note, isBlocked = isBlocked))
        val vm = viewModel(ProfileTarget.User("ola"), loggedInSession(dispatcher))
        advanceUntilIdle()
        return vm
    }

    @Test
    fun theProfileShowsTheNoteOfItsViewer() = runTest(dispatcher) {
        val vm = openProfile("poznany na zlocie")
        assertEquals("poznany na zlocie", vm.note())
    }

    @Test
    fun aProfileWithoutANoteOrWithABlankOneShowsNone() = runTest(dispatcher) {
        assertNull(openProfile(note = null).note())
        assertNull(openProfile(note = "   ").note())
    }

    @Test
    fun theHeaderMapperKeepsTheNoteAsWrittenAndBoundsIt() {
        val ui = testUserProfile("ola", note = "  linia 1\nlinia 2  ").toHeaderUi(ZoneId.of("Europe/Warsaw"))
        assertEquals("linia 1\nlinia 2", ui.note)
        val long = testUserProfile("ola", note = "x".repeat(NOTE_MAX_CHARS + 500)).toHeaderUi(ZoneId.of("Europe/Warsaw"))
        assertTrue(long.note!!.length <= NOTE_MAX_CHARS + 1)
    }

    @Test
    fun theEditorOpensOnTheCurrentNote() = runTest(dispatcher) {
        val vm = openProfile("stara treść")
        vm.openNoteEditor { logins++ }
        val editor = assertNotNull(vm.current.noteEditor)
        assertEquals("stara treść", editor.draft)
        assertTrue(editor.hasNote)
        assertEquals(0, logins)
    }

    @Test
    fun theEditorForAUserWithoutANoteStartsEmpty() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        val editor = assertNotNull(vm.current.noteEditor)
        assertEquals("", editor.draft)
        assertFalse(editor.hasNote)
    }

    @Test
    fun aGuestIsSentToTheLoginAndGetsNoEditor() = runTest(dispatcher) {
        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola"))
        val vm = viewModel(ProfileTarget.User("ola"), guestSession(dispatcher))
        advanceUntilIdle()
        vm.openNoteEditor { logins++ }
        assertEquals(1, logins)
        assertNull(vm.current.noteEditor)
    }

    @Test
    fun theOwnProfileOffersNoNote() = runTest(dispatcher) {
        viewer.set("ola")
        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = "x"))
        val vm = viewModel(ProfileTarget.User("ola"), loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.openNoteEditor { logins++ }
        assertNull(vm.current.noteEditor)
        assertEquals(0, logins)
    }

    @Test
    fun savingAnEditedNoteUsesAPutShowsItAndClosesTheEditor() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("  nowa treść  ")
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertEquals(listOf("  nowa treść  "), users.savedNotes)
        assertTrue("note:ola:true" in users.calls)
        assertEquals("nowa treść", vm.note())
        assertNull(vm.current.noteEditor)
    }

    @Test
    fun savingTheFirstNoteIsACreate() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("pierwsza")
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertTrue("note:ola:false" in users.calls)
        assertEquals("pierwsza", vm.note())
    }

    @Test
    fun aBlankDraftIsNotSaved() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("   ")
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertTrue(users.calls.none { it.startsWith("note:") })
        assertNotNull(vm.current.noteEditor)
    }

    @Test
    fun aDoubleTapOnSaveSendsOneRequestAndTheEditorStaysLockedUntilTheAnswer() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("x")
        users.noteGate = CompletableDeferred()
        vm.saveNote { logins++ }
        vm.saveNote { logins++ }
        runCurrent()
        assertTrue(assertNotNull(vm.current.noteEditor).busy)
        vm.setNoteDraft("changed meanwhile")
        vm.closeNoteEditor()
        assertEquals("x", vm.current.noteEditor?.draft, "a busy editor takes no edit and cannot be closed")
        users.noteGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, users.calls.count { it.startsWith("note:") })
        assertNull(vm.current.noteEditor)
    }

    @Test
    fun aRefusalStaysInTheEditorWithTheServersWords() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("za długa")
        users.noteResult = ApiResult.Err(ApiError.Validation("HTTP 400", mapOf("content" to listOf("Treść jest za długa."))))
        vm.saveNote { logins++ }
        advanceUntilIdle()
        val editor = assertNotNull(vm.current.noteEditor)
        assertFalse(editor.busy)
        assertEquals("za długa", editor.draft, "the text is kept so that it can be corrected")
        val refusal = assertNotNull(editor.refusal)
        assertTrue(refusal.validation)
        assertEquals("Treść jest za długa.", refusal.serverText)
        assertEquals("stara", vm.note(), "the old note is still shown")
    }

    @Test
    fun aNetworkFailureKeepsTheDraft() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("nowa")
        users.noteResult = ApiResult.Err(ApiError.Network(RuntimeException("x")))
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertEquals(FailureReason.Network, vm.current.noteEditor?.refusal?.reason)
        assertEquals("nowa", vm.current.noteEditor?.draft)
    }

    @Test
    fun anEndedSessionOpensTheLoginAndKeepsTheDraft() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("nowa")
        users.noteResult = ApiResult.Err(ApiError.Unauthorized)
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals("nowa", vm.current.noteEditor?.draft)
        assertFalse(vm.current.noteEditor!!.busy)
    }

    @Test
    fun deletingTheNoteRemovesItAndClosesTheEditor() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        vm.deleteNote { logins++ }
        advanceUntilIdle()
        assertTrue("deleteNote:ola" in users.calls)
        assertNull(vm.note())
        assertNull(vm.current.noteEditor)
    }

    @Test
    fun deletingANoteThatIsAlreadyGoneIsDone() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        users.noteResult = ApiResult.Err(ApiError.NotFound)
        vm.deleteNote { logins++ }
        advanceUntilIdle()
        assertNull(vm.note())
        assertNull(vm.current.noteEditor)
    }

    @Test
    fun aFailedDeleteKeepsTheNote() = runTest(dispatcher) {
        val vm = openProfile("stara")
        vm.openNoteEditor { logins++ }
        users.noteResult = ApiResult.Err(ApiError.Server(500))
        vm.deleteNote { logins++ }
        advanceUntilIdle()
        assertEquals("stara", vm.note())
        assertEquals(FailureReason.Server, vm.current.noteEditor?.refusal?.reason)
    }

    @Test
    fun thereIsNothingToDeleteWhenThereIsNoNote() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.deleteNote { logins++ }
        advanceUntilIdle()
        assertTrue(users.calls.none { it.startsWith("deleteNote:") })
    }

    @Test
    fun theNoteTextNeverLandsInTheCallLog() = runTest(dispatcher) {

        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("tajna treść")
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertTrue(users.calls.none { "tajna" in it })
        assertIs<ProfileHeaderState.Content>(vm.current.header)
    }

    @Test
    fun theDraftIsBoundedAtTwiceTheLimit() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("x".repeat(USER_NOTE_MAX_LENGTH * 5))
        assertEquals(USER_NOTE_MAX_LENGTH * 2, vm.current.noteEditor?.draft?.length)
    }

    @Test
    fun aNoteLongerThanTheLimitFromTheSiteCanBeDeletedButNotSavedAsItIs() = runTest(dispatcher) {
        val vm = openProfile(note = "x".repeat(USER_NOTE_MAX_LENGTH + 300))
        vm.openNoteEditor { logins++ }
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertTrue(users.calls.none { it.startsWith("note:") }, "nothing is sent for a text over the limit")
        assertNotNull(vm.current.noteEditor, "and the editor stays, so that the text can be shortened or deleted")
        vm.deleteNote { logins++ }
        advanceUntilIdle()
        assertNull(vm.note())
    }

    @Test
    fun theLimitIsMeasuredOnTheTrimmedText() = runTest(dispatcher) {
        val vm = openProfile(note = null)
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("  " + "x".repeat(USER_NOTE_MAX_LENGTH) + "  ")
        vm.saveNote { logins++ }
        advanceUntilIdle()
        assertTrue("note:ola:false" in users.calls, "exactly the limit after trimming is accepted")
    }

    @Test
    fun theNoteTextNeverShowsInToString() = runTest(dispatcher) {
        val vm = openProfile(note = "tajna notatka")
        vm.openNoteEditor { logins++ }
        assertFalse("tajna" in vm.current.noteEditor.toString())
        assertFalse("tajna" in (vm.current.header as ProfileHeaderState.Content).profile.toString())
        assertFalse("tajna" in vm.current.toString())
    }

    private suspend fun loggedInAs(name: String): SessionManager {
        val session = guestWhoCanLogIn(dispatcher)
        session.login(Credentials(username = name, password = "not-a-real-password"))
        return session
    }

    @Test
    fun anAccountSwitchRemovesTheNoteAndTheEditorBeforeTheProfileIsAskedAgain() = runTest(dispatcher) {
        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = "notatka konta A"))
        val session = loggedInAs("a")
        val vm = viewModel(ProfileTarget.User("ola"), session)
        advanceUntilIdle()
        vm.openNoteEditor { logins++ }
        assertNotNull(vm.current.noteEditor)

        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = null))
        users.gate = CompletableDeferred()
        session.login(Credentials(username = "b", password = "not-a-real-password"))
        runCurrent()
        assertNull(vm.current.noteEditor)
        assertNull(vm.note(), "the previous account's note is gone while the profile is being loaded again")
        users.gate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.note())
    }

    @Test
    fun aLogoutRemovesTheNoteAndTheEditorToo() = runTest(dispatcher) {
        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = "notatka"))
        val session = loggedInAs("a")
        val vm = viewModel(ProfileTarget.User("ola"), session)
        advanceUntilIdle()
        vm.openNoteEditor { logins++ }
        users.gate = CompletableDeferred()
        session.logout()
        runCurrent()
        assertNull(vm.current.noteEditor)
        assertNull(vm.note())
    }

    @Test
    fun theAnswerOfASaveThatWasOutWhenTheAccountChangedIsDropped() = runTest(dispatcher) {
        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = "stara"))
        val session = loggedInAs("a")
        val vm = viewModel(ProfileTarget.User("ola"), session)
        advanceUntilIdle()
        vm.openNoteEditor { logins++ }
        vm.setNoteDraft("nowa notatka konta A")
        users.noteGate = CompletableDeferred()
        vm.saveNote { logins++ }
        runCurrent()

        users.profiles["ola"] = ApiResult.Ok(testUserProfile("ola", note = null))
        session.login(Credentials(username = "b", password = "not-a-real-password"))
        advanceUntilIdle()
        users.noteGate!!.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.note(), "A's saved text must not show under B")
        assertNull(vm.current.noteEditor)
    }

    @Test
    fun aBlockedProfileIsRememberedAsBlocked() = runTest(dispatcher) {
        openProfile(isBlocked = true)
        assertTrue(blocked.isBlocked("OLA"))
    }

    @Test
    fun theBlockButtonTellsTheStoreAndTheUndoToo() = runTest(dispatcher) {
        val vm = openProfile(isBlocked = false)
        assertFalse(blocked.isBlocked("ola"))
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertTrue(blocked.isBlocked("ola"))
        vm.toggleBlock(false) { logins++ }
        advanceUntilIdle()
        assertFalse(blocked.isBlocked("ola"))
    }

    @Test
    fun aRefusedBlockPutsTheStoreBack() = runTest(dispatcher) {
        val vm = openProfile(isBlocked = false)
        users.writeResult = ApiResult.Err(ApiError.Server(500))
        vm.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertFalse(vm.current.relation.blocked)
        assertFalse(blocked.isBlocked("ola"))
    }
}
