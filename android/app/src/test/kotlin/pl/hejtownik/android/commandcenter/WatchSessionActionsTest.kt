package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.commandcenter.demo.DemoWatchControls
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.demo.DemoLiveFetcher
import pl.hejtownik.core.livewatch.demo.DemoWatchList
import pl.hejtownik.core.livewatch.hits.WatchCardView
import pl.hejtownik.core.livewatch.source.LiveFeed
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class WatchSessionActionsTest {
    private val scheduler = TestCoroutineScheduler()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private class Flaky(private val inner: WatchControls, var answer: WatchChange) : WatchControls by inner {
        val accounts = mutableListOf<String?>()
        override var account: String? = "mod_a"
        override suspend fun ignoreAuthor(account: String?, username: String, until: Instant?) = answer.also { accounts += account }
        override suspend fun ignorePost(account: String?, slug: String, until: Instant) = answer.also { accounts += account }
        override suspend fun snoozeEntry(account: String?, entryId: String, until: Instant) = answer.also { accounts += account }
    }

    private class Rig(scheduler: TestCoroutineScheduler, answer: WatchChange) {
        val clock = VirtualClock(scheduler)
        val controls = Flaky(DemoWatchControls(clock, DemoWatchList.entries), answer)
        val hits = controls.hitsWatch(clock)
        private val feed = LiveFeed(PulseLimits.POST_CAPACITY, PulseLimits.COMMENT_CAPACITY)
        private val fetcher = DemoLiveFetcher(clock = clock, sink = feed, scan = hits)
        val session = CommandCenterSession(
            fetcher = fetcher,
            feed = feed,
            history = LiveHistory(clock),
            clock = clock,
            dispatcher = StandardTestDispatcher(scheduler),
            dayOf = fetcher::dayOf,
            profile = LiveProfile.Zwykly,
            refreshSession = { fetcher.sessionRenewable.value },
            hits = hits,
            watch = controls,
        )
        val first: WatchCardView get() = session.state.value.watch.items.filterIsInstance<WatchCardView>().first()
    }

    private fun rig(answer: WatchChange): Rig = Rig(scheduler, answer).also {
        it.session.start()
        scheduler.runCurrent()
        it.session.setScreenStarted(true)
        scheduler.advanceTimeBy(240.seconds)
        scheduler.runCurrent()
        assertTrue(it.hits.state.value.hits.isNotEmpty(), "the demo gave hits")
    }

    @Test
    fun aSavedMuteHidesTheHitsAndReportsSaved() {
        val rig = rig(WatchChange.Saved)
        val author = checkNotNull(rig.first.author)
        var told: WatchChange? = null
        rig.session.watchActions.ignoreAuthor(author, null) { told = it }
        scheduler.runCurrent()
        assertEquals(WatchChange.Saved, told)
        assertTrue(rig.hits.state.value.hits.none { it.match.authorName.equals(author, ignoreCase = true) })
    }

    @Test
    fun aMuteThePhoneDidNotKeepStillHidesTheHitsForNowAndSaysSo() {
        val rig = rig(WatchChange.NotKept)
        val entry = rig.first.reasons.first().entryId
        var told: WatchChange? = null
        rig.session.watchActions.snoozeWord(entry, rig.clock.now() + 60.seconds) { told = it }
        scheduler.runCurrent()
        assertEquals(WatchChange.NotKept, told)
        assertTrue(rig.hits.state.value.hits.none { record -> record.match.entryIds.all { it == entry } })
    }

    @Test
    fun aMuteThatChangedNothingKeepsTheHitsAndSaysSo() {
        val rig = rig(WatchChange.Unavailable)
        val before = rig.hits.state.value.hits.size
        val slug = checkNotNull(rig.first.postSlug)
        var told: WatchChange? = null
        rig.session.watchActions.ignoreThread(slug, rig.clock.now() + 60.seconds) { told = it }
        scheduler.runCurrent()
        assertEquals(WatchChange.Unavailable, told)
        assertEquals(before, rig.hits.state.value.hits.size)
    }

    @Test
    fun theAccountIsReadWhenTheTapIsMadeAndHandedToTheChange() {
        val rig = rig(WatchChange.Saved)
        rig.session.watchActions.ignoreAuthor("demo_x", null)
        rig.controls.account = "mod_b"
        rig.session.watchActions.ignoreThread("slug", rig.clock.now() + 60.seconds)
        scheduler.runCurrent()
        assertEquals(listOf<String?>("mod_a", "mod_b"), rig.controls.accounts)
    }
}
