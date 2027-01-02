package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.android.settings.CommandCenterSettings
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.ModeratorLevel
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class CommandCenterViewModelTest {

    private val scheduler = TestCoroutineScheduler()
    private val main = StandardTestDispatcher(scheduler)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Opened(val session: CommandCenterSession, val fetcher: FakeFetcher)

    private class FakeSessions(private val scheduler: TestCoroutineScheduler, private val viewer: ViewerStore) : CommandCenterSessions {
        val opened = mutableListOf<Opened>()
        val profiles = mutableListOf<LiveProfile>()
        var script: (LiveSource, Int) -> FetchOutcome = { _, _ -> FetchOutcome.Success() }

        override fun open(profile: LiveProfile): CommandCenterSession {
            profiles += profile
            val clock = VirtualClock(scheduler)
            val feed = LiveFeed()
            val fetcher = FakeFetcher(clock, feed).also { it.script = script }
            val session = CommandCenterSession(
                fetcher = fetcher,
                feed = feed,
                history = LiveHistory(clock),
                clock = clock,
                dispatcher = StandardTestDispatcher(scheduler),
                dayOf = { it.toEpochMilliseconds() / 86_400_000L },
                profile = profile,
                onBaseForbidden = { viewer.revokeModerator() },
            )
            opened += Opened(session, fetcher)
            return session
        }
    }

    private fun viewerWith(vararg roles: String) = ViewerStore().also {
        if (roles.isNotEmpty()) it.setAccount(Account(username = "mod", roles = roles.toList()).toViewerAccount())
    }

    private fun advance(by: Duration) {
        scheduler.advanceTimeBy(by)
        scheduler.runCurrent()
    }

    private val messages = SnackbarController()

    private fun build(viewer: ViewerStore, settings: MemoryLocalSettings = MemoryLocalSettings()): Pair<CommandCenterViewModel, FakeSessions> {
        val sessions = FakeSessions(scheduler, viewer)
        val vm = CommandCenterViewModel(sessions, viewer, settings, messages)
        scheduler.runCurrent()
        return vm to sessions
    }

    @Test
    fun theStaffBreakdownAccessIsTheViewersLevelAndTheOptInAndOffByDefault() {
        val viewer = viewerWith("ROLE_USER", "ROLE_ADMIN")
        val settings = MemoryLocalSettings()
        val (vm, _) = build(viewer, settings)

        assertEquals(StaffAccess(ModeratorLevel.Admin, breakdownOptIn = false), vm.staffAccess.value)
        assertFalse(vm.staffAccess.value.breakdownAllowed, "an admin who did not switch it on gets none")

        settings.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = true)) }
        scheduler.runCurrent()
        assertTrue(vm.staffAccess.value.breakdownAllowed)

        viewer.revokeModerator()
        scheduler.runCurrent()
        assertFalse(vm.staffAccess.value.breakdownAllowed, "the switch alone never opens it for anyone below an admin")
    }

    @Test
    fun aJuniorModeratorWithTheSwitchOnStillGetsNoBreakdown() {
        val settings = MemoryLocalSettings(pl.hejtownik.android.settings.LocalSettings(commandCenter = CommandCenterSettings(staffBreakdown = true)))
        val (vm, _) = build(viewerWith("ROLE_USER", "ROLE_MODERATOR_1"), settings)

        assertTrue(vm.staffAccess.value.breakdownOptIn)
        assertFalse(vm.staffAccess.value.breakdownAllowed)
    }

    @Test
    fun aPlainUserGetsNoSessionAndSendsNothing() {
        val (vm, sessions) = build(viewerWith("ROLE_USER"))
        vm.setScreenStarted(true)
        advance(10.minutes)
        assertEquals(0, sessions.opened.size)
        assertFalse(vm.allowed.value)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
    }

    @Test
    fun aGuestGetsNoSessionAndSendsNothing() {
        val (vm, sessions) = build(viewerWith())
        vm.setScreenStarted(true)
        advance(10.minutes)
        assertEquals(0, sessions.opened.size)
        assertFalse(vm.allowed.value)
    }

    @Test
    fun aJuniorModeratorGetsTheSessionAndItPollsOnlyWhileTheScreenIsStarted() {
        val (vm, sessions) = build(viewerWith("ROLE_MODERATOR_1"))
        assertTrue(vm.allowed.value)
        assertEquals(1, sessions.opened.size)
        assertIs<CommandCenterScreenState.Ready>(vm.state.value)
        advance(5.minutes)
        assertEquals(0, sessions.opened.single().fetcher.calls.size, "a screen that is not started asks nothing")
        vm.setScreenStarted(true)
        advance(1.minutes)
        assertTrue(sessions.opened.single().fetcher.calls.isNotEmpty())
        vm.setScreenStarted(false)
        advance(1.minutes)
        val atStop = sessions.opened.single().fetcher.calls.size
        advance(20.minutes)
        assertEquals(atStop, sessions.opened.single().fetcher.calls.size)
    }

    @Test
    fun losingTheRoleClosesTheSessionAtOnce() {
        val viewer = viewerWith("ROLE_MODERATOR")
        val (vm, sessions) = build(viewer)
        vm.setScreenStarted(true)
        advance(1.minutes)
        val calls = sessions.opened.single().fetcher.calls.size
        viewer.revokeModerator()
        advance(1.minutes)
        assertFalse(vm.allowed.value)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
        advance(20.minutes)
        assertEquals(calls, sessions.opened.single().fetcher.calls.size, "nothing is requested after the role is gone")
    }

    @Test
    fun aForbiddenSecondaryReadDoesNotTurnTheModeratorModeOff() {
        val viewer = viewerWith("ROLE_MODERATOR_1")
        val sessions = FakeSessions(scheduler, viewer).also { it.script = { source, _ -> if (source == LiveSource.Comments) FetchOutcome.Forbidden() else FetchOutcome.Success() } }
        val vm = CommandCenterViewModel(sessions, viewer, MemoryLocalSettings(), messages)
        scheduler.runCurrent()
        vm.setScreenStarted(true)
        advance(5.minutes)
        assertEquals(ModeratorLevel.Moderator1, viewer.moderatorLevel.value, "a refused widget does not turn the mode off")
        assertTrue(vm.allowed.value)
    }

    @Test
    fun aForbiddenBaseReadHidesTheModeratorModeAsTheReportQueueDoes() {
        val viewer = viewerWith("ROLE_MODERATOR_1")
        val sessions = FakeSessions(scheduler, viewer).also { it.script = { source, _ -> if (source == LiveSource.Reports) FetchOutcome.Forbidden() else FetchOutcome.Success() } }
        val vm = CommandCenterViewModel(sessions, viewer, MemoryLocalSettings(), messages)
        scheduler.runCurrent()
        vm.setScreenStarted(true)
        advance(5.minutes)
        assertEquals(ModeratorLevel.User, viewer.moderatorLevel.value)
        assertFalse(vm.allowed.value)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
    }

    @Test
    fun anotherAccountGetsAFreshSessionAndTheOldOneStopsAsking() {
        val viewer = viewerWith("ROLE_MODERATOR_1")
        val (vm, sessions) = build(viewer)
        vm.setScreenStarted(true)
        advance(1.minutes)
        val first = sessions.opened.single()
        viewer.set("other")
        viewer.setAccount(Account(username = "other", roles = listOf("ROLE_MODERATOR")).toViewerAccount())
        advance(1.minutes)
        assertEquals(2, sessions.opened.size)
        val calls = first.fetcher.calls.size
        advance(10.minutes)
        assertEquals(calls, first.fetcher.calls.size, "the previous account's session is closed")
        assertTrue(sessions.opened.last().fetcher.calls.isNotEmpty())
    }

    @Test
    fun theStoredProfileOpensTheSessionAndAChangeReachesIt() {
        val settings = MemoryLocalSettings().also { it.update { s -> s.copy(commandCenter = CommandCenterSettings(LiveProfile.Czujny)) } }
        val (vm, sessions) = build(viewerWith("ROLE_MODERATOR_1"), settings)
        assertEquals(listOf(LiveProfile.Czujny), sessions.profiles)
        vm.setProfile(LiveProfile.Oszczedny)
        advance(1.minutes)
        assertEquals(LiveProfile.Oszczedny, settings.settings.value.commandCenter.profile)
        assertEquals(LiveProfile.Oszczedny, sessions.opened.single().session.state.value.status.profile)
        assertEquals(1, sessions.opened.size, "a new profile does not restart the session")
    }

    @Test
    fun losingTheRoleSaysSoOnceAndAKeptRoleSaysNothing() {
        val viewer = viewerWith("ROLE_MODERATOR")
        val (_, sessions) = build(viewer)
        assertNull(messages.current.value, "a moderator is told nothing")
        viewer.revokeModerator()
        advance(1.minutes)
        assertEquals(SnackbarText.ModeratorRoleLost, messages.current.value?.text)
        val said = messages.current.value
        viewer.setAccount(Account(username = "mod", roles = listOf("ROLE_USER")).toViewerAccount())
        advance(1.minutes)
        assertSame(said, messages.current.value, "the same loss is not said again")
        assertEquals(1, sessions.opened.size)
    }

    @Test
    fun aScreenRestoredWithoutTheRoleSaysSoToo() {
        build(viewerWith("ROLE_USER"))
        assertEquals(SnackbarText.ModeratorRoleLost, messages.current.value?.text)
    }

    @Test
    fun aSessionOutOfSightForTenMinutesIsClosedAndComingBackOpensAFreshOne() {
        val (vm, sessions) = build(viewerWith("ROLE_MODERATOR_1"))
        vm.setScreenStarted(true)
        advance(1.minutes)
        val first = sessions.opened.single()
        vm.setScreenStarted(false)
        advance(9.minutes)
        assertEquals(1, sessions.opened.size)
        vm.setScreenStarted(true)
        advance(30.seconds)
        assertSame(first, sessions.opened.single(), "back within the time keeps the session (and what it has read)")
        vm.setScreenStarted(false)
        advance(11.minutes)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
        val calls = first.fetcher.calls.size
        advance(10.minutes)
        assertEquals(calls, first.fetcher.calls.size)
        vm.setScreenStarted(true)
        advance(1.minutes)
        assertEquals(2, sessions.opened.size)
        assertNotSame(first, sessions.opened.last())
        assertIs<CommandCenterScreenState.Ready>(vm.state.value)
        assertTrue(sessions.opened.last().fetcher.calls.isNotEmpty())
    }

    @Test
    fun aWatchChangeWithNoSessionChangesNothingAndTheMuteIsToldInASnackbar() {
        val (vm, _) = build(viewerWith("ROLE_USER"))
        var told: WatchChange? = null
        vm.watchActions.ignoreAuthor("demo_x", null) { told = it }
        assertEquals(WatchChange.Unavailable, told)
        messages.current.value?.let { messages.dismissed(it) }
        assertEquals(SnackbarText.WatchChangeFailed(notKept = false), messages.current.value?.text)
    }
}
