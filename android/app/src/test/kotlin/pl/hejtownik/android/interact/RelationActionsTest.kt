package pl.hejtownik.android.interact

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RelationActionsTest {

    private val dispatcher = StandardTestDispatcher()
    private val appScope = CoroutineScope(dispatcher + SupervisorJob())
    private val messages = SnackbarController()
    private var loggedIn = true
    private val state = MutableStateFlow(RelationState())

    private class Writes : RelationWrites {
        val calls = mutableListOf<String>()
        var result: ApiResult<Unit> = ApiResult.Ok(Unit)
        var gate: CompletableDeferred<Unit>? = null

        private suspend fun call(name: String): ApiResult<Unit> {
            calls += name
            gate?.await()
            return result
        }

        override suspend fun follow() = call("follow")
        override suspend fun unfollow() = call("unfollow")
        override suspend fun block() = call("block")
        override suspend fun unblock() = call("unblock")
    }

    private val writes = Writes()
    private var logins = 0

    @AfterTest
    fun tearDown() = appScope.cancel()

    private fun actions(subject: RelationSubject = RelationSubject.User, name: String = "kasia") = RelationActions(
        subject = subject,
        name = name,
        runner = InteractionRunner({ loggedIn }, appScope, messages),
        messages = messages,
        writes = writes,
        change = { transform -> state.update(transform) },
    )

    @Test
    fun followingShowsAtOnceAndSendsOneFollow() = runTest(dispatcher) {
        val relations = actions()
        writes.gate = CompletableDeferred()
        relations.toggleFollow(wantsFollowed = true) { logins++ }
        assertTrue(state.value.followed, "applied in the tap, before any answer")
        assertEquals(emptyList(), writes.calls, "nothing is sent before the dispatcher runs")
        runCurrent()
        assertEquals(listOf("follow"), writes.calls)
        writes.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(RelationState(followed = true, blocked = false), state.value)
        assertEquals(0, logins)
    }

    @Test
    fun aSuccessIsAnnouncedWithAnUndoThatTakesItBackWithoutAnnouncingAgain() = runTest(dispatcher) {
        val relations = actions(name = "kasia")
        relations.toggleFollow(true) { logins++ }
        advanceUntilIdle()
        val message = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.RelationChanged(RelationSubject.User, Relation.Follow, added = true, name = "kasia"), message.text)
        assertEquals(SnackbarActionLabel.Undo, message.action?.label)

        messages.performAction(message)
        advanceUntilIdle()
        assertEquals(listOf("follow", "unfollow"), writes.calls)
        assertFalse(state.value.followed)
        assertNull(messages.current.value, "the undo is not announced in turn")
    }

    @Test
    fun aGuestIsSentToTheLoginAndNothingChangesOrIsSent() = runTest(dispatcher) {
        loggedIn = false
        val relations = actions()
        relations.toggleFollow(true) { logins++ }
        relations.toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertEquals(2, logins)
        assertEquals(RelationState(), state.value)
        assertEquals(emptyList(), writes.calls)
        assertNull(messages.current.value)
    }

    @Test
    fun aRefusalPutsTheChangeBackAndOffersARetry() = runTest(dispatcher) {
        writes.result = ApiResult.Err(ApiError.Server(500))
        actions().toggleFollow(true) { logins++ }
        assertTrue(state.value.followed)
        advanceUntilIdle()
        assertFalse(state.value.followed, "put back")
        val message = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.WriteFailed(WriteKind.FollowUser, FailureReason.Server, "kasia"), message.text)
        assertEquals(SnackbarActionLabel.Retry, message.action?.label)

        writes.result = ApiResult.Ok(Unit)
        messages.performAction(message)
        advanceUntilIdle()
        assertTrue(state.value.followed)
        assertEquals(listOf("follow", "follow"), writes.calls)
    }

    @Test
    fun aBlockedViewerGetsTheForbiddenReasonOfTheUserKind() = runTest(dispatcher) {

        writes.result = ApiResult.Err(ApiError.Forbidden)
        actions().toggleFollow(true) { logins++ }
        advanceUntilIdle()
        assertFalse(state.value.followed)
        assertEquals(
            SnackbarText.WriteFailed(WriteKind.FollowUser, FailureReason.Forbidden, "kasia"),
            messages.current.value?.text,
        )
    }

    @Test
    fun anEndedSessionPutsItBackAndOpensTheLoginWithoutAMessage() = runTest(dispatcher) {
        writes.result = ApiResult.Err(ApiError.Unauthorized)
        actions().toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertFalse(state.value.blocked)
        assertEquals(1, logins)
        assertNull(messages.current.value)
    }

    @Test
    fun theServerAlreadyHoldingTheStateIsNotAFailure() = runTest(dispatcher) {
        writes.result = ApiResult.Err(ApiError.Conflict)
        actions().toggleFollow(true) { logins++ }
        advanceUntilIdle()
        assertTrue(state.value.followed)
        assertIs<SnackbarText.RelationChanged>(messages.current.value?.text)

        state.value = RelationState(followed = true)
        writes.result = ApiResult.Err(ApiError.NotFound)
        actions().toggleFollow(false) { logins++ }
        advanceUntilIdle()
        assertFalse(state.value.followed)
    }

    @Test
    fun aSecondTapWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        val relations = actions()
        writes.gate = CompletableDeferred()
        relations.toggleFollow(true) { logins++ }
        runCurrent()
        relations.toggleFollow(false) { logins++ }
        runCurrent()
        assertEquals(listOf("follow"), writes.calls)
        assertTrue(state.value.followed)
        writes.gate!!.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun followAndBlockAreIndependentSwitches() = runTest(dispatcher) {
        val relations = actions()
        writes.gate = CompletableDeferred()
        relations.toggleFollow(true) { logins++ }
        relations.toggleBlock(true) { logins++ }
        runCurrent()
        assertEquals(listOf("follow", "block"), writes.calls, "one in flight does not hold the other")
        assertEquals(RelationState(followed = true, blocked = true), state.value)
        writes.gate!!.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun blockingAnnouncesTheBlockAndItsUndoUnblocks() = runTest(dispatcher) {
        actions(name = "kasia").toggleBlock(true) { logins++ }
        advanceUntilIdle()
        val message = assertNotNull(messages.current.value)
        assertEquals(SnackbarText.RelationChanged(RelationSubject.User, Relation.Block, added = true, name = "kasia"), message.text)
        messages.performAction(message)
        advanceUntilIdle()
        assertEquals(listOf("block", "unblock"), writes.calls)
        assertFalse(state.value.blocked)
    }

    @Test
    fun aTagUsesTheTagKindsAndWords() = runTest(dispatcher) {
        writes.result = ApiResult.Err(ApiError.Server(503))
        actions(subject = RelationSubject.Tag, name = "kot").toggleBlock(true) { logins++ }
        advanceUntilIdle()
        assertEquals(SnackbarText.WriteFailed(WriteKind.BlockTag, FailureReason.Server, "kot"), messages.current.value?.text)

        writes.result = ApiResult.Ok(Unit)
        messages.performAction(assertNotNull(messages.current.value))
        advanceUntilIdle()
        assertEquals(
            SnackbarText.RelationChanged(RelationSubject.Tag, Relation.Block, added = true, name = "kot"),
            messages.current.value?.text,
        )
    }

    @Test
    fun everyDirectionOfEverySubjectHasItsOwnWriteKind() {
        val kinds = listOf(RelationSubject.User, RelationSubject.Tag).flatMap { subject ->
            listOf(Relation.Follow, Relation.Block).flatMap { relation -> listOf(true, false).map { writeKindOf(subject, relation, it) } }
        }
        assertEquals(8, kinds.toSet().size)
    }
}
