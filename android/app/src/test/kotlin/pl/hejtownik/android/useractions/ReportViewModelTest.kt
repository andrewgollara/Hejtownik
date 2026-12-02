package pl.hejtownik.android.useractions

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.REPORT_TEXT_MAX_LENGTH
import pl.hejtownik.core.repo.ReportReason
import pl.hejtownik.core.repo.ReportRepository
import pl.hejtownik.core.repo.ReportTarget
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class FakeReportRepository : ReportRepository {
    class Call(val target: ReportTarget, val reason: ReportReason, val details: String?)

    val calls = mutableListOf<Call>()
    var answer: ApiResult<Unit> = ApiResult.Ok(Unit)
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun report(target: ReportTarget, reason: ReportReason, details: String?): ApiResult<Unit> {
        calls += Call(target, reason, details)
        gate?.await()
        return answer
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ReportViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val reports = FakeReportRepository()
    private var logins = 0

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(session: SessionManager) = ReportViewModel(reports, session)

    private val needLogin: () -> Unit get() = { logins++ }

    private val user = ReportTarget.User("troll")

    @Test
    fun aGuestIsSentToTheLoginAndNothingOpens() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        vm.start(user, needLogin)
        assertEquals(1, logins)
        assertNull(vm.state.value)
    }

    @Test
    fun theSheetStartsOnTheChoiceWithNothingChosen() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        val state = assertNotNull(vm.state.value)
        assertEquals(ReportPhase.Choosing, state.phase)
        assertNull(state.reason)
        assertFalse(state.canReview)
        assertEquals(0, logins)
    }

    @Test
    fun youCannotGoOnWithoutAReason() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.review()
        assertEquals(ReportPhase.Choosing, vm.state.value?.phase)
    }

    @Test
    fun theOtherReasonNeedsAText() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.Other)
        vm.review()
        assertEquals(ReportPhase.Choosing, vm.state.value?.phase, "no text, no confirmation")
        vm.setDetails("   ")
        vm.review()
        assertEquals(ReportPhase.Choosing, vm.state.value?.phase)
        vm.setDetails("Podszywa się pod mnie.")
        vm.review()
        assertEquals(ReportPhase.Confirming, vm.state.value?.phase)
    }

    @Test
    fun theTextIsCutAtTheLimit() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.Other)
        vm.setDetails("x".repeat(REPORT_TEXT_MAX_LENGTH + 50))
        assertEquals(REPORT_TEXT_MAX_LENGTH, vm.state.value?.details?.length)
    }

    @Test
    fun nothingIsSentBeforeTheConfirmationStep() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.submit(needLogin)
        advanceUntilIdle()
        assertTrue(reports.calls.isEmpty(), "submit from the choice step sends nothing")
    }

    @Test
    fun aConfirmedReportIsSentOnceAndThanked() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.HarassmentAndAggression)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        val call = reports.calls.single()
        assertEquals(user, call.target)
        assertEquals(ReportReason.HarassmentAndAggression, call.reason)
        assertNull(call.details, "only the other reason carries a text")
        assertEquals(ReportPhase.Sent, vm.state.value?.phase)
    }

    @Test
    fun theOtherReasonSendsItsText() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(ReportTarget.Post("wpis"), needLogin)
        vm.choose(ReportReason.Other)
        vm.setDetails("Reklama ukryta jako opinia")
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        assertEquals("Reklama ukryta jako opinia", reports.calls.single().details)
    }

    @Test
    fun aDoubleTapOnSendSendsOneReport() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.gate = CompletableDeferred()
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        vm.submit(needLogin)
        runCurrent()
        vm.submit(needLogin)
        assertEquals(ReportPhase.Sending, vm.state.value?.phase)
        reports.gate?.complete(Unit)
        advanceUntilIdle()
        vm.submit(needLogin)
        advanceUntilIdle()
        assertEquals(1, reports.calls.size)
    }

    @Test
    fun theSheetCannotBeClosedWhileSending() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.gate = CompletableDeferred()
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        runCurrent()
        vm.dismiss()
        assertNotNull(vm.state.value)
        reports.gate?.complete(Unit)
        advanceUntilIdle()
        vm.dismiss()
        assertNull(vm.state.value)
    }

    @Test
    fun theSameTargetIsNotReportedTwiceWhileThisScreenIsOpen() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        vm.dismiss()
        vm.start(user, needLogin)
        assertEquals(ReportPhase.Sent, vm.state.value?.phase)
        assertTrue(vm.state.value?.alreadySent == true)
        vm.submit(needLogin)
        advanceUntilIdle()
        assertEquals(1, reports.calls.size)
        vm.dismiss()
        vm.start(ReportTarget.Comment("c1"), needLogin)
        assertEquals(ReportPhase.Choosing, vm.state.value?.phase, "another target starts fresh")
    }

    @Test
    fun theKeyOfASentTargetIgnoresCase() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(ReportTarget.User("Troll"), needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        vm.dismiss()
        vm.start(ReportTarget.User("TROLL"), needLogin)
        assertTrue(vm.state.value?.alreadySent == true)
    }

    @Test
    fun startingAnotherReportWhileOneIsBeingSentChangesNothing() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.gate = CompletableDeferred()
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        runCurrent()
        vm.start(ReportTarget.Post("inny"), needLogin)
        assertEquals(user, vm.state.value?.target)
        assertEquals(ReportPhase.Sending, vm.state.value?.phase)
        reports.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(ReportPhase.Sent, vm.state.value?.phase)
        assertEquals(user, vm.state.value?.target)
    }

    @Test
    fun theTextOfOtherNeverShowsInToString() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.Other)
        vm.setDetails("tajna skarga")
        assertFalse("tajna" in vm.state.value.toString(), vm.state.value.toString())
    }

    @Test
    fun aRefusalKeepsThePersonOnTheConfirmationWithTheServersWords() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.answer = ApiResult.Err(ApiError.Validation("HTTP 422", mapOf("reason" to listOf("Wybierz powód."))))
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        val state = assertNotNull(vm.state.value)
        assertEquals(ReportPhase.Confirming, state.phase)
        val refusal = assertNotNull(state.refusal)
        assertTrue(refusal.validation)
        assertEquals("Wybierz powód.", refusal.serverText)

        reports.answer = ApiResult.Ok(Unit)
        vm.submit(needLogin)
        advanceUntilIdle()
        assertEquals(ReportPhase.Sent, vm.state.value?.phase)
        assertEquals(2, reports.calls.size)
    }

    @Test
    fun aForbiddenAnswerCarriesTheServersTextBoundedAndClean() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.answer = ApiResult.Err(ApiError.Forbidden, detail = "Konto‮ zawieszone.\n\nSkontaktuj się z nami " + "x".repeat(400))
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        val refusal = assertNotNull(vm.state.value?.refusal)
        assertEquals(FailureReason.Forbidden, refusal.reason)
        assertTrue(refusal.serverText.startsWith("Konto zawieszone. Skontaktuj się z nami"), refusal.serverText)
        assertFalse('‮' in refusal.serverText)
        assertTrue(refusal.serverText.length <= 201)
    }

    @Test
    fun anEndedSessionOpensTheLoginAndKeepsTheConfirmation() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.answer = ApiResult.Err(ApiError.Unauthorized)
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        assertEquals(1, logins)
        assertEquals(ReportPhase.Confirming, vm.state.value?.phase)
        assertNull(vm.state.value?.refusal)
    }

    @Test
    fun aNetworkFailureIsAFailureNotAThankYou() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        reports.answer = ApiResult.Err(ApiError.Network(RuntimeException("boom")))
        vm.start(user, needLogin)
        vm.choose(ReportReason.SpamFlood)
        vm.review()
        vm.submit(needLogin)
        advanceUntilIdle()
        assertEquals(FailureReason.Network, vm.state.value?.refusal?.reason)
        assertEquals(ReportPhase.Confirming, vm.state.value?.phase)
    }

    @Test
    fun goingBackReturnsToTheChoiceKeepingIt() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start(user, needLogin)
        vm.choose(ReportReason.FalseInformation)
        vm.review()
        vm.backToChoice()
        assertEquals(ReportPhase.Choosing, vm.state.value?.phase)
        assertEquals(ReportReason.FalseInformation, vm.state.value?.reason)
    }
}
