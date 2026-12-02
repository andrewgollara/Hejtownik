package pl.hejtownik.android.interact

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class InteractionRunnerTest {

    private val dispatcher = StandardTestDispatcher()

    private val appScope = CoroutineScope(dispatcher + SupervisorJob())
    private val messages = SnackbarController()
    private var loggedIn = true
    private val log = mutableListOf<String>()

    @AfterTest
    fun tearDown() = appScope.cancel()

    private fun toggle(
        key: String = "like:a",
        wantsOn: Boolean = true,
        applies: Boolean = true,
        gate: CompletableDeferred<Unit>? = null,
        alreadySoCounts: Boolean = true,
        result: () -> ApiResult<Unit> = { ApiResult.Ok(Unit) },
    ) = Toggle(
        key = key,
        what = WriteKind.Like,
        target = "a",
        wantsOn = wantsOn,
        onRequireLogin = { log += "login" },
        applyOptimistic = { log += "apply"; applies },
        rollback = { log += "rollback" },
        write = { log += "write"; gate?.await(); result() },
        onDone = { log += "done" },
        onFinished = { log += "finished" },
        alreadySoCounts = alreadySoCounts,
    )

    @Test
    fun aGuestIsSentToTheLoginAndNothingElseHappens() = runTest(dispatcher) {
        loggedIn = false
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle())
        advanceUntilIdle()
        assertEquals(listOf("login"), log)
        assertNull(messages.current.value)
    }

    @Test
    fun theChangeIsShownBeforeTheServerHasAnswered() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle(gate = gate))
        assertEquals(listOf("apply"), log, "applied synchronously, in the tap")
        runCurrent()
        assertEquals(listOf("apply", "write"), log)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "done", "finished"), log)
        assertNull(messages.current.value)
    }

    @Test
    fun aSecondTapOnTheSameTargetWhileTheFirstIsInFlightIsIgnored() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle(gate = gate))
        runCurrent()
        runner.run(toggle(gate = gate, wantsOn = false))
        runCurrent()
        assertEquals(listOf("apply", "write"), log)
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, log.count { it == "write" })
    }

    @Test
    fun anotherTargetIsNotBlockedByTheFirst() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle(key = "like:a", gate = gate))
        runner.run(toggle(key = "like:b", gate = gate))
        runCurrent()
        assertEquals(2, log.count { it == "write" })
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun theTargetIsFreeAgainWhenTheWriteHasFinished() = runTest(dispatcher) {
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle())
        advanceUntilIdle()
        runner.run(toggle(wantsOn = false))
        advanceUntilIdle()
        assertEquals(2, log.count { it == "write" })
    }

    @Test
    fun aToggleThatChangesNothingSendsNothingAndDoesNotBlockTheTarget() = runTest(dispatcher) {
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle(applies = false))
        advanceUntilIdle()
        assertEquals(listOf("apply"), log)
        runner.run(toggle())
        advanceUntilIdle()
        assertEquals(1, log.count { it == "write" })
    }

    @Test
    fun aFailureRollsBackAndOffersToTryAgain() = runTest(dispatcher) {
        var answer: ApiResult<Unit> = ApiResult.Err(ApiError.Network(IOException("offline")))
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle { answer })
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "rollback", "finished"), log)
        val shown = messages.current.value!!
        assertEquals(SnackbarText.WriteFailed(WriteKind.Like, FailureReason.Network, "a"), shown.text)
        assertEquals(SnackbarActionLabel.Retry, shown.action!!.label)

        answer = ApiResult.Ok(Unit)
        log.clear()
        messages.performAction(shown)
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "done", "finished"), log)
        assertNull(messages.current.value)
    }

    @Test
    fun tryingAgainAfterTheSessionEndedGoesToTheLoginNotToTheServer() = runTest(dispatcher) {
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle { ApiResult.Err(ApiError.Server(500)) })
        advanceUntilIdle()
        val shown = messages.current.value!!
        loggedIn = false
        log.clear()
        messages.performAction(shown)
        advanceUntilIdle()
        assertEquals(listOf("login"), log)
    }

    @Test
    fun anAlreadyDoneConflictIsASuccess() = runTest(dispatcher) {
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle(wantsOn = true) { ApiResult.Err(ApiError.Conflict) })
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "done", "finished"), log)
        assertNull(messages.current.value)
    }

    @Test
    fun anEndedSessionRollsBackAndGoesToTheLoginInsteadOfShowingAFailure() = runTest(dispatcher) {

        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle { ApiResult.Err(ApiError.Unauthorized) })
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "rollback", "login", "finished"), log)
        assertNull(messages.current.value, "the login screen is the explanation")
    }

    @Test
    fun aWriteThatBlowsUpStillEndsAndFreesTheTarget() = runTest(dispatcher) {

        val quiet = CoroutineScope(dispatcher + SupervisorJob() + CoroutineExceptionHandler { _, _ -> })
        val runner = InteractionRunner({ loggedIn }, quiet, messages)
        runner.run(toggle { error("not promised") })
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "finished"), log)
        log.clear()
        runner.run(toggle { ApiResult.Ok(Unit) })
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "done", "finished"), log, "the target is free again")
        quiet.cancel()
    }

    @Test
    fun aFailureWithoutARetryableReasonStillExplainsItself() = runTest(dispatcher) {
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle { ApiResult.Err(ApiError.Forbidden) })
        advanceUntilIdle()
        val shown = messages.current.value!!
        assertIs<SnackbarText.WriteFailed>(shown.text)
        assertEquals(FailureReason.Forbidden, (shown.text as SnackbarText.WriteFailed).reason)
        assertTrue(shown.action != null)
    }

    @Test
    fun aToggleThatHasNoSuchThingAsAlreadySoFailsOnConflictAndOnNotFound() = runTest(dispatcher) {

        for (error in listOf(ApiError.Conflict, ApiError.NotFound)) {
            log.clear()
            val runner = InteractionRunner({ loggedIn }, appScope, messages)
            runner.run(toggle(key = "setting:$error", wantsOn = error == ApiError.Conflict, alreadySoCounts = false) { ApiResult.Err(error) })
            advanceUntilIdle()
            assertEquals(listOf("apply", "write", "rollback", "finished"), log, error.toString())
            assertIs<SnackbarText.WriteFailed>(messages.current.value?.text)
            messages.current.value?.let { messages.dismissed(it) }
        }
    }

    @Test
    fun aToggleThatHasNoSuchThingAsAlreadySoStillTakesASuccessAndAnEndedSession() = runTest(dispatcher) {
        val runner = InteractionRunner({ loggedIn }, appScope, messages)
        runner.run(toggle(key = "a", alreadySoCounts = false))
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "done", "finished"), log)
        log.clear()
        runner.run(toggle(key = "b", alreadySoCounts = false) { ApiResult.Err(ApiError.Unauthorized) })
        advanceUntilIdle()
        assertEquals(listOf("apply", "write", "rollback", "login", "finished"), log)
    }
}
