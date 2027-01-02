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
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.source.LiveBatch
import pl.hejtownik.core.livewatch.source.LiveDecision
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

@OptIn(ExperimentalCoroutinesApi::class)
class CommandCenterRoleChangeTest {
    private val scheduler = TestCoroutineScheduler()
    private val main = StandardTestDispatcher(scheduler)
    private val messages = SnackbarController()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(main)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Opened(val session: CommandCenterSession, val fetcher: FakeFetcher)

    private inner class FakeSessions(private val viewer: ViewerStore) : CommandCenterSessions {
        val opened = mutableListOf<Opened>()
        var script: (LiveSource, Int) -> FetchOutcome = { _, _ -> FetchOutcome.Success() }

        override fun open(profile: LiveProfile): CommandCenterSession {
            val clock = VirtualClock(scheduler)
            val feed = LiveFeed()
            val fetcher = FakeFetcher(clock, feed).also {
                it.script = script
                it.write = { source, now, target ->
                    if (source == LiveSource.Posts) target.posts(LiveBatch(listOf(post("p-${opened.size}", now)), now, baseline = false)) else FakeFetcher.defaultWrite(source, now, target)
                }
            }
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
            return session.also { opened += Opened(it, fetcher) }
        }
    }

    private fun account(name: String, role: String) = Account(username = name, roles = listOf(role)).toViewerAccount()

    private fun viewerOf(role: String) = ViewerStore().also { it.setAccount(account("mod", role)) }

    private fun advance(by: Duration) {
        scheduler.advanceTimeBy(by)
        scheduler.runCurrent()
    }

    private fun running(viewer: ViewerStore, sessions: FakeSessions = FakeSessions(viewer)): Pair<CommandCenterViewModel, FakeSessions> {
        val vm = CommandCenterViewModel(sessions, viewer, MemoryLocalSettings(), messages)
        scheduler.runCurrent()
        vm.setScreenStarted(true)
        advance(1.minutes)
        return vm to sessions
    }

    @Test
    fun levelRaised_theSameSessionKeepsRunningAndNothingIsSaid() {
        val viewer = viewerOf("ROLE_MODERATOR_1")
        val (vm, sessions) = running(viewer)
        val calls = sessions.opened.single().fetcher.calls.size
        viewer.setAccount(account("mod", "ROLE_ADMIN"))
        advance(1.minutes)
        assertEquals(1, sessions.opened.size, "a promotion needs no restart and no new session")
        assertTrue(sessions.opened.single().fetcher.calls.size > calls)
        assertEquals(CommandCenterGate.visibleWidgets(ModeratorLevel.Admin), vm.visibleWidgets.value)
        assertNull(messages.current.value)
    }

    @Test
    fun aUserWhoBecomesAModerator_thePanelOpensWithoutARestart() {
        val viewer = viewerOf("ROLE_USER")
        val sessions = FakeSessions(viewer)
        val vm = CommandCenterViewModel(sessions, viewer, MemoryLocalSettings(), messages)
        scheduler.runCurrent()
        vm.setScreenStarted(true)
        advance(1.minutes)
        assertEquals(0, sessions.opened.size)
        assertFalse(vm.allowed.value)
        viewer.setAccount(account("mod", "ROLE_MODERATOR_1"))
        advance(1.minutes)
        assertTrue(vm.allowed.value)
        assertEquals(1, sessions.opened.size)
        assertIs<CommandCenterScreenState.Ready>(vm.state.value)
        assertTrue(sessions.opened.single().fetcher.calls.isNotEmpty())
    }

    @Test
    fun anAdminWhoIsDemotedInTheMiddleOfASessionLosesTheNamesOfWhoDecidedInMemory() {
        val viewer = viewerOf("ROLE_ADMIN")
        val (_, sessions) = running(viewer)
        val feed = sessions.opened.single().session.feed
        feed.decisions(
            LiveBatch(
                listOf(LiveDecision("d1", TestEpoch, rejected = false, actions = listOf("deleted"), reason = null, moderator = "szef")),
                TestEpoch, baseline = false, gap = false, missedAtLeast = 0,
            ),
        )
        assertEquals("szef", feed.decisions.value.items.single().moderator)

        viewer.setAccount(account("mod", "ROLE_MODERATOR_1"))
        advance(1.minutes)

        assertEquals(listOf("d1"), feed.decisions.value.items.map { it.uuid }, "the decisions stay, only who decided them goes")
        assertNull(feed.decisions.value.items.single().moderator)
        assertSame(feed, sessions.opened.single().session.feed, "the session goes on")
    }

    @Test
    fun anAdminWhoStaysAnAdminKeepsTheNames() {
        val viewer = viewerOf("ROLE_ADMIN")
        val (_, sessions) = running(viewer)
        val feed = sessions.opened.single().session.feed
        feed.decisions(LiveBatch(listOf(LiveDecision("d1", TestEpoch, rejected = false, actions = emptyList(), reason = null, moderator = "szef")), TestEpoch, baseline = false, gap = false, missedAtLeast = 0))

        viewer.setAccount(account("mod", "ROLE_ADMIN"))
        advance(1.minutes)

        assertEquals("szef", feed.decisions.value.items.single().moderator)
    }

    @Test
    fun levelLowered_sessionKeepsRunning_widgetsAboveTheNewLevelHide_noRoleLostMessage() {
        val viewer = viewerOf("ROLE_ADMIN")
        val (vm, sessions) = running(viewer)
        assertEquals(CommandCenterWidget.entries.toSet(), vm.visibleWidgets.value)
        val first = sessions.opened.single()
        val calls = first.fetcher.calls.size
        viewer.setAccount(account("mod", "ROLE_MODERATOR_1"))
        advance(1.minutes)
        assertSame(first, sessions.opened.single(), "the same session goes on")
        assertTrue(first.fetcher.calls.size > calls, "and keeps polling")
        assertIs<CommandCenterScreenState.Ready>(vm.state.value)
        assertEquals(CommandCenterGate.visibleWidgets(ModeratorLevel.Moderator1), vm.visibleWidgets.value)
        assertNull(messages.current.value)
    }

    @Test
    fun everyWidgetOfTheTableHasItsOwnLevelAndAHigherOneNeverHidesWhatALowerOneSees() {
        for (widget in CommandCenterWidget.entries) {
            val seenBy = ModeratorLevel.entries.filter { widget in CommandCenterGate.visibleWidgets(it) }
            assertTrue(ModeratorLevel.User !in seenBy, "no widget for a plain user: $widget")
            for (level in ModeratorLevel.entries.filter { it.hasAtLeast(widget.minLevel) && CommandCenterGate.allows(it) }) {
                assertTrue(widget in CommandCenterGate.visibleWidgets(level), "$widget at $level")
            }
        }
        assertEquals(emptySet(), CommandCenterGate.visibleWidgets(ModeratorLevel.User))
    }

    @Test
    fun levelRevoked_schedulerStopsMemoryIsClearedPanelClosesWithOneSnackbar() {
        val viewer = viewerOf("ROLE_MODERATOR")
        val (vm, sessions) = running(viewer)
        assertTrue(vm.widgets.value.posts.items.isNotEmpty(), "something was read")
        val first = sessions.opened.single()
        val calls = first.fetcher.calls.size
        viewer.revokeModerator()
        advance(1.minutes)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
        assertEquals(LiveWidgets.Empty, vm.widgets.value)
        assertEquals(emptySet(), vm.visibleWidgets.value)
        assertFalse(vm.allowed.value)
        assertEquals(SnackbarText.ModeratorRoleLost, messages.current.value?.text)
        advance(20.minutes)
        assertEquals(calls, first.fetcher.calls.size, "nothing is requested after the role is gone")
    }

    @Test
    fun forbiddenOnTheBase_isTheSameAsRevoked() {
        val viewer = viewerOf("ROLE_MODERATOR_1")
        val sessions = FakeSessions(viewer).also { it.script = { source, _ -> if (source == LiveSource.Reports) FetchOutcome.Forbidden() else FetchOutcome.Success() } }
        val (vm, _) = running(viewer, sessions)
        assertEquals(ModeratorLevel.User, viewer.moderatorLevel.value)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
        assertEquals(LiveWidgets.Empty, vm.widgets.value)
        assertEquals(SnackbarText.ModeratorRoleLost, messages.current.value?.text)
    }

    @Test
    fun forbiddenOnASecondarySource_keepsTheModeratorMode() {
        val viewer = viewerOf("ROLE_MODERATOR_1")
        val sessions = FakeSessions(viewer).also { it.script = { source, _ -> if (source == LiveSource.Comments) FetchOutcome.Forbidden() else FetchOutcome.Success() } }
        val (vm, _) = running(viewer, sessions)
        assertEquals(ModeratorLevel.Moderator1, viewer.moderatorLevel.value)
        assertTrue(vm.allowed.value)
        assertNull(messages.current.value)
    }

    @Test
    fun accountSwitch_theOldSessionStopsTheNewAccountStartsEmptyAndNothingIsSaid() {
        val viewer = viewerOf("ROLE_MODERATOR")
        val (vm, sessions) = running(viewer)
        val first = sessions.opened.single()
        val calls = first.fetcher.calls.size
        assertTrue(vm.widgets.value.posts.items.isNotEmpty())
        viewer.set(null)
        scheduler.runCurrent()
        assertEquals(LiveWidgets.Empty, vm.widgets.value, "between the two accounts the panel holds nothing")
        viewer.set("other")
        viewer.setAccount(account("other", "ROLE_MODERATOR_1"))
        scheduler.runCurrent()
        assertEquals(2, sessions.opened.size)
        assertNotSame(first.session, sessions.opened.last().session)
        assertTrue(vm.widgets.value.posts.items.none { "p-1" == it.uuid }, "the other account never sees what the first one read")
        advance(10.minutes)
        assertEquals(calls, first.fetcher.calls.size)
        assertNull(messages.current.value, "a switch is not a lost role")
        assertEquals(CommandCenterGate.visibleWidgets(ModeratorLevel.Moderator1), vm.visibleWidgets.value)
    }

    @Test
    fun logout_closesTheSessionClearsMemoryAndIsSilent() {
        val viewer = viewerOf("ROLE_MODERATOR")
        val (vm, sessions) = running(viewer)
        val first = sessions.opened.single()
        val calls = first.fetcher.calls.size
        viewer.set(null)
        advance(1.minutes)
        assertEquals(CommandCenterScreenState.Closed, vm.state.value)
        assertEquals(LiveWidgets.Empty, vm.widgets.value)
        assertFalse(vm.allowed.value)
        assertNull(messages.current.value, "a logout says nothing about a lost role")
        advance(20.minutes)
        assertEquals(calls, first.fetcher.calls.size)
        assertEquals(1, sessions.opened.size, "nothing was opened for nobody")
    }
}
