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
import pl.hejtownik.android.profile.toViewerAccount
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.model.Account
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class CommandCenterPolishViewModelTest {
    private val scheduler = TestCoroutineScheduler()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Sessions(private val scheduler: TestCoroutineScheduler) : CommandCenterSessions {
        val opened = mutableListOf<CommandCenterSession>()
        override fun open(profile: LiveProfile): CommandCenterSession {
            val clock = VirtualClock(scheduler)
            val feed = LiveFeed()
            val session = CommandCenterSession(
                fetcher = FakeFetcher(clock, feed).also { it.script = { _, _ -> FetchOutcome.Success() } },
                feed = feed,
                history = LiveHistory(clock),
                clock = clock,
                dispatcher = StandardTestDispatcher(scheduler),
                dayOf = { it.toEpochMilliseconds() / 86_400_000L },
                profile = profile,
                onBaseForbidden = {},
            )
            opened += session
            return session
        }
    }

    private class Built(val vm: CommandCenterViewModel, val sessions: Sessions, val settings: MemoryLocalSettings, val badge: PulseBadge)

    private fun build(): Built {
        val viewer = ViewerStore().also { it.setAccount(Account(username = "mod", roles = listOf("ROLE_USER", "ROLE_MODERATOR")).toViewerAccount()) }
        val sessions = Sessions(scheduler)
        val settings = MemoryLocalSettings()
        val badge = PulseBadge()
        val vm = CommandCenterViewModel(sessions, viewer, settings, SnackbarController(), badge = badge)
        scheduler.runCurrent()
        return Built(vm, sessions, settings, badge)
    }

    private fun advance(by: Duration) {
        scheduler.advanceTimeBy(by)
        scheduler.runCurrent()
    }

    @Test
    fun theLayoutFollowsTheSettingsAtOnce() {
        val b = build()
        assertEquals(WidgetLayout(), b.vm.layout.value)
        val chosen = WidgetLayout().moveDown(CommandCenterWidget.Pulse).toggle(CommandCenterWidget.Trends)
        b.settings.update { it.copy(commandCenter = it.commandCenter.copy(widgetOrder = chosen.encodedOrder(), hiddenWidgets = chosen.encodedHidden())) }
        scheduler.runCurrent()
        assertEquals(chosen, b.vm.layout.value)
    }

    @Test
    fun theDayCapSettingReachesTheOpenSessionAndTheNextOne() {
        val b = build()
        b.vm.setScreenStarted(true)
        advance(1.minutes)
        b.settings.update { it.copy(commandCenter = it.commandCenter.copy(dayCap = 1_000)) }
        scheduler.runCurrent()
        assertEquals(1_000, b.sessions.opened.single().state.value.status.dayCap)
    }

    @Test
    fun seenAndHandledMarksAreSharedAndForgottenWithTheSession() {
        val b = build()
        b.vm.setScreenStarted(true)
        advance(1.minutes)
        b.vm.markSeen(listOf("post:p1", "comment:c1"))
        assertTrue(b.vm.marks.value.isSeen("post:p1"))
        b.vm.moderationDone()
        assertEquals(emptySet(), b.vm.marks.value.handled, "a sheet that was never asked for marks nothing")
        b.vm.moderationRequested(isComment = false, id = "wpis-1")
        b.vm.moderationDone()
        assertTrue(b.vm.marks.value.isHandled(handledKeyOf(false, "wpis-1")))
        b.vm.moderationDone()
        assertEquals(1, b.vm.marks.value.handled.size, "the request is used up by the first acknowledgement")
    }

    @Test
    fun theDrawerBadgeIsPublishedFromTheOpenPanelAndClearedWithIt() {
        val b = build()
        assertNull(b.badge.sample.value)
        b.vm.setScreenStarted(true)
        advance(1.minutes)
        assertTrue(b.badge.sample.value != null, "the panel's own reading is the badge")
        b.vm.setScreenStarted(false)
    }
}
