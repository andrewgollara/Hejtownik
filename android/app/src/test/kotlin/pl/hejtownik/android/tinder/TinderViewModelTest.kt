package pl.hejtownik.android.tinder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.Candidate
import pl.hejtownik.core.repo.ContentFlags
import pl.hejtownik.core.repo.Harvest
import pl.hejtownik.core.repo.LatestPost
import pl.hejtownik.core.repo.OwnWords
import pl.hejtownik.core.repo.Refined
import pl.hejtownik.core.repo.Stop
import pl.hejtownik.core.repo.RefusalCause
import pl.hejtownik.core.repo.StopReason
import pl.hejtownik.core.repo.WordMatchRepository
import pl.hejtownik.core.repo.WordMatchSession
import pl.hejtownik.core.repo.WordRead
import pl.hejtownik.core.words.MatchLevel
import pl.hejtownik.core.words.StemCount
import pl.hejtownik.core.words.WordProfile
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun stemsOf(prefix: String, count: Int, each: Int = 3) = (0 until count).associate { "$prefix$it" to StemCount(each, "$prefix$it") }

internal fun profileOf(shared: Int, own: Int, tag: String) = WordProfile(stemsOf("c", shared) + stemsOf("${tag}x", own), tokenTotal = 220, docCount = 6)

internal class FakeWordRepository(private val people: Int = 10) : WordMatchRepository {
    val viewerProfile = WordProfile(stemsOf("c", 30), tokenTotal = 300, docCount = 8)
    val refined = mutableListOf<String>()
    var ownCalls = 0
    var harvests = 0
    var runs = 0
    var cooldown: Long? = null
    var cooldownWhy: StopReason? = null
    var cooldownWhat: RefusalCause? = null
    var stop: Stop? = null
    var error: ApiError? = null
    var latest: WordRead<List<LatestPost>> = WordRead(listOf(LatestPost("wpis-a", "Pierwszy wpis", 1_000, listOf("rower"))))

    private fun name(i: Int) = "osoba_$i"

    override fun beginRun() {
        runs++
    }

    override suspend fun cooldownUntilMillis(): Long? = cooldown

    override suspend fun cooldownReason(): StopReason? = cooldownWhy

    override suspend fun cooldownCause(): RefusalCause? = cooldownWhat

    override suspend fun ownWords(viewer: String, excluded: Set<String>, flags: ContentFlags): WordRead<OwnWords> {
        ownCalls++
        return WordRead(OwnWords(viewerProfile, listOf("rower"), listOf("sport"), false))
    }

    override suspend fun harvest(viewer: String, own: OwnWords?, localBlocked: Set<String>, flags: ContentFlags, force: Boolean): WordRead<Harvest> {
        harvests++
        val candidates = (0 until people).filter { name(it) !in localBlocked }.map { Candidate(name(it), "Gwiazdor", "https://cdn.hejto.pl/${name(it)}.png", WordProfile.Empty) }
        return WordRead(Harvest(candidates, candidates.map { it.username }.toSet(), 5, 5))
    }

    override suspend fun refine(username: String, viewer: String, knownNames: Set<String>, flags: ContentFlags): WordRead<Refined?> {
        error?.let { return WordRead(null, stop, it) }
        stop?.let { return WordRead(null, it) }
        refined += username
        val i = username.removePrefix("osoba_").toInt()
        return WordRead(Refined(profileOf(shared = 20 - i, own = 20, tag = "o$i"), listOf(LatestPost("wpis-$i", "Wpis $i", 1_000, emptyList()))))
    }

    override suspend fun latestPosts(username: String, flags: ContentFlags): WordRead<List<LatestPost>> = latest
}

@OptIn(ExperimentalCoroutinesApi::class)
class TinderViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val repo = FakeWordRepository()
    private val words = MemoryWordCacheStore()
    private val store = MemoryTinderStore(onState)
    private val blocked = BlockedUsersStore()
    private val viewer = ViewerStore().apply { set("kasia") }
    private val enabled = MutableStateFlow(true)
    private var clock = 10_000L

    private fun viewModel(session: SessionManager, repository: WordMatchRepository = repo) = TinderViewModel(
        session = WordMatchSession(repository, words, now = { clock }),
        repository = repository,
        sessionManager = session,
        viewer = viewer,
        blocked = blocked,
        store = store,
        enabled = enabled,
        now = { clock },
    )

    private val TinderViewModel.current get() = state.value
    private fun TinderViewModel.names() = current.deck.map { it.username }

    private fun nearestRead(skip: Set<String> = emptySet()) = repo.refined.filter { it !in skip }.minBy { it.removePrefix("osoba_").toInt() }

    private suspend fun kotlinx.coroutines.test.TestScope.opened(): TinderViewModel {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start()
        advanceUntilIdle()
        return vm
    }

    @Test
    fun aGuestGetsNothingAndNothingIsRead() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        vm.start()
        advanceUntilIdle()
        assertEquals(TinderLoad.NotSignedIn, vm.current.load)
        assertEquals(0, repo.ownCalls + repo.harvests + repo.refined.size)
    }

    @Test
    fun anOffDeckReadsNothing() = runTest(dispatcher) {
        enabled.value = false
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start()
        advanceUntilIdle()
        assertEquals(0, repo.ownCalls + repo.harvests + repo.refined.size)
    }

    @Test
    fun theDeckOpensReadsAWindowOfEightAndPutsTheNearestWordsFirst() = runTest(dispatcher) {
        val vm = opened()
        assertEquals(TinderLoad.Ready, vm.current.load)
        assertEquals(8, repo.refined.size, "a window of eight, not everybody")
        assertEquals(nearestRead(), vm.current.current?.username)
        assertEquals(MatchLevel.Strong, vm.current.current?.level)
        assertNull(vm.current.notice)
        assertEquals(1, repo.runs)
    }

    @Test
    fun theWindowGrowsOnlyWhenTheViewerNearsTheEndOfTheReadOnes() = runTest(dispatcher) {
        val vm = opened()
        vm.pass()
        vm.pass()
        advanceUntilIdle()
        assertEquals(8, repo.refined.size, "six cards are still left")
        repeat(3) { vm.pass() }
        advanceUntilIdle()
        assertEquals(10, repo.refined.size, "three cards left: the next window is read, and there is nobody beyond ten")
    }

    @Test
    fun aMatchIsRecordedWithItsLevelWordsAndTheSheetOpensWithTheLatestPosts() = runTest(dispatcher) {
        val vm = opened()
        val first = vm.current.current!!.username
        vm.match()
        advanceUntilIdle()
        assertEquals(listOf(first), store.state.value.matchNames)
        val record = store.state.value.matches.single()
        assertEquals("Gwiazdor", record.rank)
        assertEquals(10_000L, record.matchedAtMillis)
        val sheet = vm.current.sheet
        assertEquals(first, sheet?.match?.username)
        assertEquals(listOf("Wpis ${first.removePrefix("osoba_")}"), (sheet?.posts as TinderPosts.Loaded).posts.map { it.title })
        vm.dismissSheet()
        assertNull(vm.current.sheet)
        assertEquals(nearestRead(skip = setOf(first)), vm.current.current?.username)
    }

    @Test
    fun aPassedPersonIsGoneAndUndoBringsThemBackFirst() = runTest(dispatcher) {
        val vm = opened()
        val first = vm.current.current!!.username
        vm.pass()
        assertEquals(nearestRead(skip = setOf(first)), vm.current.current?.username)
        assertTrue(vm.current.canUndo)
        vm.undo()
        assertEquals(first, vm.current.current?.username)
        assertTrue(store.state.value.swipes.isEmpty())
        assertFalse(vm.current.canUndo)
    }

    @Test
    fun undoingAMatchTakesTheMatchBackAndClosesTheSheet() = runTest(dispatcher) {
        val vm = opened()
        vm.match()
        vm.undo()
        assertTrue(store.state.value.matches.isEmpty())
        assertNull(vm.current.sheet)
    }

    @Test
    fun theEndOfTheDeckOffersRejectedAgainAndFurtherSearch() = runTest(dispatcher) {
        val vm = opened()
        repeat(3) {
            while (vm.current.current != null) vm.pass()
            advanceUntilIdle()
        }
        assertTrue(vm.current.endOfDeck)
        assertTrue(vm.current.hasPasses)
        assertTrue(vm.current.canSearchFurther)
        vm.showRejectedAgain()
        assertEquals(10, vm.current.deck.size)
        vm.forgetEverything()
        assertTrue(store.state.value.swipes.isEmpty())
    }

    @Test
    fun furtherSearchStartsOnlyWhenAskedAndRunsANewWave() = runTest(dispatcher) {
        val vm = opened()
        val harvests = repo.harvests
        advanceUntilIdle()
        assertEquals(harvests, repo.harvests, "nothing searches by itself")
        vm.searchFurther()
        advanceUntilIdle()
        assertEquals(harvests + 1, repo.harvests)
        assertEquals(2, repo.runs)
    }

    @Test
    fun aRefusalShowsItsNoticeAndKeepsWhatWasRead() = runTest(dispatcher) {
        repo.stop = Stop(StopReason.RateLimited, 99_000)
        val vm = opened()
        assertEquals(TinderNoticeKind.RateLimited, vm.current.notice?.kind)
        assertEquals(99_000L, vm.current.notice?.untilMillis)
    }

    @Test
    fun aPersistedCooldownIsShownWithItsTime() = runTest(dispatcher) {
        repo.cooldown = 500_000
        val vm = opened()
        assertEquals(TinderNotice(TinderNoticeKind.Cooldown, 500_000), vm.current.notice)
    }

    @Test
    fun aCooldownMetAgainSaysWhyItWasStartedAndOneWithoutAKnownReasonOnlyWhenItEnds() = runTest(dispatcher) {
        val cases = mapOf(
            StopReason.RateLimited to TinderNoticeKind.RateLimited,
            StopReason.Refused to TinderNoticeKind.Refused,
            StopReason.RefusedSeveral to TinderNoticeKind.RefusedSeveral,
        )
        for ((why, kind) in cases) {
            repo.cooldown = 500_000
            repo.cooldownWhy = why
            repo.stop = Stop(StopReason.Cooldown, 500_000, why)
            val vm = opened()
            assertEquals(TinderNotice(kind, 500_000), vm.current.notice, "$why")
        }
        repo.cooldownWhy = null
        repo.stop = Stop(StopReason.Cooldown, 500_000)
        assertEquals(TinderNotice(TinderNoticeKind.Cooldown, 500_000), opened().current.notice)
    }

    @Test
    fun theNoticeCarriesTheEndpointAndStatusThatStartedTheCooldown() = runTest(dispatcher) {
        repo.cooldown = 500_000
        repo.cooldownWhy = StopReason.Refused
        repo.cooldownWhat = RefusalCause("/post-comments", 403)
        repo.stop = Stop(StopReason.Cooldown, 500_000, StopReason.Refused)
        assertEquals(TinderNotice(TinderNoticeKind.Refused, 500_000, RefusalCause("/post-comments", 403)), opened().current.notice)
    }

    @Test
    fun theDailyCapAndTheRunsOwnRefusalsEachSayTheirOwnReason() = runTest(dispatcher) {
        repo.stop = Stop(StopReason.DailyCap, 700_000)
        assertEquals(TinderNotice(TinderNoticeKind.DailyCap, 700_000), opened().current.notice)
        repo.stop = Stop(StopReason.RefusedSeveral, 800_000)
        assertEquals(TinderNotice(TinderNoticeKind.RefusedSeveral, 800_000), opened().current.notice)
        repo.stop = Stop(StopReason.Rejected)
        assertEquals(TinderNotice(TinderNoticeKind.Rejected), opened().current.notice)
    }

    @Test
    fun offlineWithNothingReadIsAnErrorAndRetryReadsAgain() = runTest(dispatcher) {
        repo.error = ApiError.Network(RuntimeException("x"))
        val vm = opened()
        assertEquals(TinderLoad.Failed(TinderProblem.Offline), vm.current.load)
        repo.error = null
        vm.retry()
        advanceUntilIdle()
        assertEquals(TinderLoad.Ready, vm.current.load)
        assertTrue(vm.current.deck.isNotEmpty())
    }

    @Test
    fun aBlockedPersonLeavesTheDeckTheMatchesAndTheCacheAtOnce() = runTest(dispatcher) {
        val vm = opened()
        val matched = vm.current.current!!.username
        vm.match()
        advanceUntilIdle()
        vm.dismissSheet()
        val other = vm.current.current!!.username
        assertTrue(words.load(clock).candidates.any { it.username == matched })
        blocked.set(matched, true)
        blocked.set(other, true)
        advanceUntilIdle()
        assertFalse(vm.names().any { it == other })
        assertTrue(store.state.value.matches.isEmpty())
        assertTrue(store.state.value.swipes.isEmpty())
        assertFalse(words.load(clock).candidates.any { it.username == matched || it.username == other })
    }

    @Test
    fun turningTheDeckOffClearsWhatIsOnScreen() = runTest(dispatcher) {
        val vm = opened()
        enabled.value = false
        advanceUntilIdle()
        assertTrue(vm.current.deck.isEmpty())
        assertNull(vm.current.sheet)
        vm.start()
        advanceUntilIdle()
        assertEquals(8, repo.refined.size, "an off deck starts nothing")
    }

    @Test
    fun leavingTheScreenCancelsWhatIsBeingRead() = runTest(dispatcher) {
        val vm = viewModel(loggedInSession(dispatcher))
        vm.start()
        vm.stop()
        advanceUntilIdle()
        assertTrue(repo.refined.isEmpty(), "nothing was read after the screen went")
        assertFalse(vm.current.reading)
        vm.start()
        advanceUntilIdle()
        assertEquals(TinderLoad.Ready, vm.current.load, "and coming back opens it")
    }

    @Test
    fun printingTheStateNeverShowsAName() = runTest(dispatcher) {
        val vm = opened()
        assertFalse("osoba_" in vm.current.toString() + vm.current.current.toString())
    }
}
