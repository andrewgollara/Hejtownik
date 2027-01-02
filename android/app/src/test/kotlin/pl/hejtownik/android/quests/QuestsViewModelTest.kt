package pl.hejtownik.android.quests

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.FakeCredentials
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.ContentPreferences
import pl.hejtownik.android.feed.FakeContentPreferences
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.repo.QuestOffer
import pl.hejtownik.core.repo.QuestProblem
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class QuestsViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val clock = TestClock()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private class RecordingPublisher : pl.hejtownik.android.quests.widget.QuestWidgetPublisher {
        val calls = mutableListOf<Pair<Int, Boolean>>()
        override fun published(items: List<pl.hejtownik.core.model.UserQuest>, questsOff: Boolean) { calls += items.size to questsOff }
    }

    private fun viewModel(
        repo: FakeQuestRepository,
        session: SessionManager,
        prefs: FakeContentPreferences = FakeContentPreferences(ContentPreferences()),
        widget: pl.hejtownik.android.quests.widget.QuestWidgetPublisher = pl.hejtownik.android.quests.widget.QuestWidgetPublisher.None,
    ) = QuestsViewModel(repo, session, prefs, clock, widget)

    private val QuestsViewModel.current get() = state.value

    private val expired = userQuest(status = QuestStatus.Expired, created = QuestNow - 30.hours)
    private val done = userQuest(status = QuestStatus.Completed, created = QuestNow - 1.hours, progress = 30)

    @Test
    fun aGuestIsAskedToLogInAndNothingIsRequested() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest()))
        val vm = viewModel(repo, guestSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.loginRequired)
        assertEquals(0, repo.lists)
        vm.refresh()
        vm.askToStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(0, repo.lists)
        assertEquals(0, repo.starts)
    }

    @Test
    fun everyReadOfTheListIsHandedToTheWidgetAndAFailureIsNot() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest(), expired))
        val widget = RecordingPublisher()
        val vm = viewModel(repo, loggedInSession(dispatcher), widget = widget)
        advanceUntilIdle()
        assertEquals(listOf(2 to false), widget.calls)
        repo.listFailure = ApiError.Network(RuntimeException("x"))
        vm.refresh()
        advanceUntilIdle()
        assertEquals(1, widget.calls.size, "a failed read publishes nothing")
    }

    @Test
    fun aGuestHandsNothingToTheWidget() = runTest(dispatcher) {
        val widget = RecordingPublisher()
        viewModel(FakeQuestRepository(listOf(userQuest())), guestSession(dispatcher), widget = widget)
        advanceUntilIdle()
        assertEquals(emptyList(), widget.calls)
    }

    @Test
    fun aMemberGetsTheListOnceAndTheRunningQuestIsTheCurrentOne() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest(), expired))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(1, repo.lists)
        assertEquals(QuestsLoad.Ready, vm.current.load)
        assertEquals("q1", vm.current.current?.uuid)
        assertEquals(1, vm.current.history.size)
        assertFalse(vm.current.canStart, "a quest is running")
        assertEquals(QuestOffer.Running, vm.current.offer)
    }

    @Test
    fun theConfirmationOpensWithoutSendingAndOnlyTheYesSendsOnce() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(expired))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.canStart)
        vm.askToStart()
        advanceUntilIdle()
        assertTrue(vm.current.askingToStart)
        assertEquals(0, repo.starts, "asking is not starting")
        repo.items = listOf(userQuest(created = QuestNow))
        vm.confirmStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(1, repo.starts, "a double tap starts once")
        assertEquals(QuestNotice.Started, vm.current.notice)
        assertEquals(2, repo.lists, "the list is read again after the start")
        assertEquals("q1", vm.current.current?.uuid)
    }

    @Test
    fun noStartWithoutTheQuestionNorAfterANo() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(expired))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(0, repo.starts, "confirm without a pending question does nothing")
        vm.askToStart()
        vm.dismissStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(0, repo.starts)

        clock.advance(48.hours)
        vm.tick()
        vm.refresh()
        vm.resume()
        advanceUntilIdle()
        assertEquals(0, repo.starts)
    }

    @Test
    fun aStartIsRefusedWhenTheListChangedUnderTheOpenQuestion() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(expired))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.askToStart()
        repo.items = listOf(userQuest())
        vm.refresh()
        advanceUntilIdle()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(0, repo.starts, "a quest started elsewhere is running now")
        assertFalse(vm.current.askingToStart)
    }

    @Test
    fun beforeTheSixHoursAreOverThereIsNoButtonAndAskingDoesNothing() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(done))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(QuestOffer.At(QuestNow - 1.hours + 6.hours), vm.current.offer)
        assertFalse(vm.current.canStart)
        vm.askToStart()
        assertFalse(vm.current.askingToStart)
        clock.advance(5.hours + 1.seconds)
        vm.tick()
        assertTrue(vm.current.canStart, "the countdown ran out")
    }

    @Test
    fun aQuestsOffAccountSaysSoAndOffersNoStart() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(expired))
        val vm = viewModel(repo, loggedInSession(dispatcher), FakeContentPreferences(ContentPreferences(questsOff = true)))
        advanceUntilIdle()
        assertTrue(vm.current.questsOff)
        assertFalse(vm.current.canStart)
        vm.askToStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(0, repo.starts)
    }

    @Test
    fun aConflictIsPutInWordsAndTheListIsReadAgain() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(expired)).apply { startResult = ApiResult.Err(ApiError.Conflict) }
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.askToStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(QuestNotice.StartFailed(QuestProblem.NotNow(null)), vm.current.notice)
        assertFalse(vm.current.starting)
        assertEquals(2, repo.lists)
        assertEquals(1, repo.starts, "no automatic second try")
    }

    @Test
    fun theServersOwnWordsOfARefusedStartReachTheNotice() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(expired)).apply { startResult = ApiResult.Err(ApiError.Conflict, "Masz już aktywne wyzwanie.") }
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.askToStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertEquals(QuestNotice.StartFailed(QuestProblem.NotNow("Masz już aktywne wyzwanie.")), vm.current.notice)
    }

    @Test
    fun theWordsOfEveryOtherRefusalAreKeptToo() = runTest(dispatcher) {
        val cases = mapOf(
            ApiResult.Err(ApiError.Forbidden, "Wyzwania wyłączone") to QuestProblem.NotAllowed("Wyzwania wyłączone"),
            ApiResult.Err(ApiError.RateLimited(null), "Zwolnij") to QuestProblem.TooManyRequests(null, "Zwolnij"),
            ApiResult.Err(ApiError.Validation("Zły stan")) to QuestProblem.Refused("Zły stan"),
        )
        for ((answer, problem) in cases) {
            val repo = FakeQuestRepository(listOf(expired)).apply { startResult = answer }
            val vm = viewModel(repo, loggedInSession(dispatcher))
            advanceUntilIdle()
            vm.askToStart()
            vm.confirmStart()
            advanceUntilIdle()
            assertEquals(QuestNotice.StartFailed(problem), vm.current.notice)
        }
    }

    @Test
    fun aFailedReadKeepsTheServersWordsAsTheProblem() = runTest(dispatcher) {
        val repo = FakeQuestRepository().apply { listFailure = ApiError.Forbidden; listFailureDetail = "Brak dostępu do wyzwań" }
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(QuestProblem.NotAllowed("Brak dostępu do wyzwań"), vm.current.problem)
    }

    @Test
    fun aFailedFirstReadShowsTheProblemAndRetryRecovers() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest())).apply { listFailure = ApiError.Server(503) }
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(QuestsLoad.Failed, vm.current.load)
        assertEquals(QuestProblem.Server, vm.current.problem)
        repo.listFailure = null
        vm.refresh()
        advanceUntilIdle()
        assertEquals(QuestsLoad.Ready, vm.current.load)
    }

    @Test
    fun aFailedRefreshKeepsTheListAndSaysSo() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest()))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        repo.listFailure = ApiError.Network(RuntimeException("x"))
        vm.refresh()
        advanceUntilIdle()
        assertEquals(QuestsLoad.Ready, vm.current.load)
        assertEquals(1, vm.current.quests.size)
        assertEquals(QuestNotice.RefreshFailed(QuestProblem.Offline), vm.current.notice)
        assertFalse(vm.current.refreshing)
    }

    @Test
    fun anEndedSessionAnswerShowsTheLoginPrompt() = runTest(dispatcher) {
        val repo = FakeQuestRepository().apply { listFailure = ApiError.Unauthorized }
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        assertTrue(vm.current.loginRequired)
    }

    @Test
    fun comingBackReadsAgainButNotMoreOftenThanEveryFifteenSeconds() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest()))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.resume()
        advanceUntilIdle()
        assertEquals(1, repo.lists)
        clock.advance(20.seconds)
        vm.resume()
        advanceUntilIdle()
        assertEquals(2, repo.lists)
    }

    @Test
    fun theClockOnlyMovesTheCountdown() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest()))
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        clock.advance(1.hours)
        vm.tick()
        advanceUntilIdle()
        assertEquals(clock.current, vm.current.now)
        assertEquals(1, repo.lists)
    }

    @Test
    fun loggingInLoadsAndLoggingOutForgetsTheAccountsQuests() = runTest(dispatcher) {
        val repo = FakeQuestRepository(listOf(userQuest()))
        val manager = guestWhoCanLogIn(dispatcher)
        val vm = viewModel(repo, manager)
        advanceUntilIdle()
        assertEquals(0, repo.lists)
        manager.login(FakeCredentials)
        advanceUntilIdle()
        assertEquals(1, repo.lists)
        assertEquals(1, vm.current.quests.size)
        manager.logout()
        advanceUntilIdle()
        assertTrue(vm.current.loginRequired)
        assertTrue(vm.current.quests.isEmpty())
        assertNull(vm.current.notice)
    }

    @Test
    fun aSlowStartBlocksASecondOne() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val repo = FakeQuestRepository(listOf(expired)).apply { startGate = gate }
        val vm = viewModel(repo, loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.askToStart()
        vm.confirmStart()
        advanceUntilIdle()
        assertTrue(vm.current.starting)
        vm.askToStart()
        assertFalse(vm.current.askingToStart, "no new question while one start is out")
        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, repo.starts)
        assertIs<QuestNotice.Started>(vm.current.notice)
    }
}
