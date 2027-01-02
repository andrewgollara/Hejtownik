package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.commandcenter.demo.DemoRun
import pl.hejtownik.android.commandcenter.demo.buildDemoRun
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.hits.WatchCardView
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class WatchHitsSessionTest {
    private val scheduler = TestCoroutineScheduler()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher(scheduler))

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun run(): DemoRun = buildDemoRun(LiveProfile.Zwykly, VirtualClock(scheduler), StandardTestDispatcher(scheduler)).also {
        it.session.start()
        scheduler.runCurrent()
        it.session.setScreenStarted(true)
    }

    private fun DemoRun.step(seconds: Int) {
        scheduler.advanceTimeBy(seconds.seconds)
        scheduler.runCurrent()
    }

    private val DemoRun.watch: WatchWidgetState get() = session.state.value.watch

    @Test
    fun theDemoSessionFillsTheWidgetAndThePulseTileFromItsOwnFetches() {
        val run = run()
        run.step(240)
        val watch = run.watch
        assertEquals(WatchPresence.Ready, watch.presence)
        assertTrue(watch.checked > 0, "items were checked: ${watch.checked}")
        assertTrue(watch.items.isNotEmpty(), "the demo list hits the scripted texts")
        assertEquals(watch.hitsLastHour, run.session.state.value.pulse.watch.value)
        run.close()
    }

    @Test
    fun ignoringAnAuthorRemovesTheirHitsAndTheNextOnesAreNotKept() {
        val run = run()
        run.step(240)
        val card = assertIs<WatchCardView>(run.watch.items.filterIsInstance<WatchCardView>().first())
        val author = assertNotNull(card.author)
        run.session.watchActions.ignoreAuthor(author, until = null)
        run.step(1)
        assertTrue(run.watch.items.filterIsInstance<WatchCardView>().none { it.author.equals(author, ignoreCase = true) })
        run.step(600)
        assertTrue(run.watch.items.filterIsInstance<WatchCardView>().none { it.author.equals(author, ignoreCase = true) })
        run.close()
    }

    @Test
    fun snoozingAWordAndDismissingAHitLeaveTheRestOfTheList() {
        val run = run()
        run.step(240)
        val cards = run.watch.items.filterIsInstance<WatchCardView>()
        val first = cards.first()
        run.session.watchActions.falseAlarm(first.key)
        run.step(1)
        assertTrue(run.watch.items.none { it.key == first.key })
        val entryId = first.reasons.first().entryId
        run.session.watchActions.snoozeWord(entryId, run.clock.now() + 1.hours)
        run.step(1)
        assertTrue(run.watch.items.filterIsInstance<WatchCardView>().none { card -> card.reasons.any { it.entryId == entryId } && card.reasons.size == 1 })
        run.close()
    }
}
