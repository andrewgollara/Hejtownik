package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.HistorySnapshot
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.TrendMetric
import pl.hejtownik.core.livewatch.TrendPeriod
import pl.hejtownik.core.livewatch.source.LiveBatch
import pl.hejtownik.core.livewatch.source.LiveFeed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private class FakeVault(var stored: HistorySnapshot? = null) : HistoryVault {
    private val state = MutableStateFlow(HistoryGeneration(0, 0))
    override val generation: StateFlow<HistoryGeneration> = state
    override val persists: Boolean = true
    var loads = 0
    val saves = mutableListOf<HistorySnapshot>()
    override suspend fun load(): HistorySnapshot? {
        loads++
        return stored
    }
    var accept = true
    override suspend fun save(snapshot: HistorySnapshot, generation: HistoryGeneration): Boolean {
        if (state.value != generation) return true
        if (!accept) return false
        saves += snapshot
        stored = snapshot
        return true
    }
    fun wipe(account: Boolean) {
        state.value = HistoryGeneration(state.value.wipes + 1, state.value.accounts + if (account) 1 else 0)
        stored = null
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class Rig(val scheduler: TestCoroutineScheduler, val vault: HistoryVault) {
    val clock = VirtualClock(scheduler)
    val feed = LiveFeed()
    val history = LiveHistory(clock)
    val fetcher = FakeFetcher(clock, feed)
    val session = CommandCenterSession(
        fetcher = fetcher,
        feed = feed,
        history = history,
        clock = clock,
        dispatcher = StandardTestDispatcher(scheduler),
        dayOf = { it.toEpochMilliseconds() / 86_400_000L },
        vault = vault,
    )

    fun advance(by: Duration) {
        scheduler.advanceTimeBy(by)
        scheduler.runCurrent()
    }

    fun open() {
        session.start()
        scheduler.runCurrent()
        session.setScreenStarted(true)
        scheduler.runCurrent()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class HistoryPersistenceTest {

    private fun earlier(clock: VirtualClock, metric: HistoryMetric, ago: Duration, value: Int): HistorySnapshot {
        val history = LiveHistory(clock)
        history.record(metric, value, at = clock.now() - ago)
        return history.snapshot()
    }

    @Test
    fun aSkippedWriteIsNotCountedAsSavedAndIsTriedAgain() = runTest {
        val vault = FakeVault().also { it.accept = false }
        val rig = Rig(testScheduler, vault)
        rig.open()
        rig.history.record(HistoryMetric.Posts, 2)
        rig.advance(3.minutes)
        assertTrue(vault.saves.isEmpty(), "the vault took nothing")

        vault.accept = true
        rig.advance(3.minutes)

        assertTrue(vault.saves.isNotEmpty(), "the same history is offered again at the next save")
        assertTrue(vault.stored!!.fine.any { it.metric == "posts" })
        rig.session.close()
        rig.scheduler.runCurrent()
    }

    @Test
    fun theStoredHistoryIsLoadedBeforeAnythingIsRecordedAndFeedsThePulseSparklines() = runTest {
        val clock = VirtualClock(testScheduler)
        val vault = FakeVault(earlier(clock, HistoryMetric.Posts, 70.minutes, 7))
        val rig = Rig(testScheduler, vault)

        rig.open()
        rig.advance(1.minutes)

        assertEquals(1, vault.loads)
        val series = rig.session.state.value.pulse.posts.series
        assertTrue(7f in series, "the posts of the earlier run are in the strip's series after the restart: $series")
        assertNotNull(rig.history.firstSampleAt)
        rig.session.close()
    }

    @Test
    fun itSavesWhileItRunsAndWhenItEnds() = runTest {
        val vault = FakeVault()
        val rig = Rig(testScheduler, vault)
        rig.open()
        rig.advance(30.seconds)
        assertTrue(vault.saves.isEmpty(), "not on every tick")

        rig.advance(40.seconds)
        assertEquals(1, vault.saves.size)

        rig.advance(10.minutes)
        val during = vault.saves.size
        rig.history.record(HistoryMetric.Posts, 5)
        rig.session.close()
        rig.scheduler.runCurrent()
        assertTrue(vault.saves.size > during, "the last numbers are kept when the session closes")
        assertTrue(vault.saves.last().fine.isNotEmpty())
    }

    @Test
    fun nothingChangedMeansNothingIsWrittenAgain() = runTest {
        val vault = FakeVault()
        val rig = Rig(testScheduler, vault)
        rig.open()
        rig.advance(3.minutes)
        rig.session.setScreenStarted(false)
        rig.advance(5.minutes)
        val saved = vault.saves.size
        rig.advance(20.minutes)
        assertEquals(saved, vault.saves.size)
        rig.session.close()
    }

    @Test
    fun aClearedHistoryEmptiesTheMemoryAndTheSessionGoesOnCollecting() = runTest {
        val clock = VirtualClock(testScheduler)
        val vault = FakeVault(earlier(clock, HistoryMetric.Posts, 70.minutes, 7))
        val rig = Rig(testScheduler, vault)
        rig.open()
        rig.advance(1.minutes)
        assertTrue(rig.history.snapshot().fine.any { it.value == 7 })

        vault.wipe(account = false)
        rig.scheduler.runCurrent()
        assertTrue(rig.history.snapshot().fine.none { it.value == 7 }, "the old numbers are gone from the screen's memory too")
        assertTrue(rig.session.state.value.trends.of(TrendPeriod.Day, TrendMetric.Posts)!!.values.none { it == 7f })

        rig.advance(5.minutes)
        assertTrue(vault.saves.isNotEmpty() && vault.stored != null, "it records and keeps again from the clean start")
        rig.session.close()
    }

    @Test
    fun theEndOfAnAccountStopsEverySavingOfThatSession() = runTest {
        val vault = FakeVault()
        val rig = Rig(testScheduler, vault)
        rig.open()
        rig.advance(4.minutes)
        vault.wipe(account = true)
        rig.scheduler.runCurrent()
        val before = vault.saves.size

        rig.advance(30.minutes)
        rig.session.close()
        rig.scheduler.runCurrent()

        assertEquals(before, vault.saves.size)
        assertEquals(null, vault.stored, "nothing of the earlier account is written back")
    }

    @Test
    fun aSessionOpenedBeforeAWipeNeverRestoresWhatWasReadBeforeIt() = runTest {
        val clock = VirtualClock(testScheduler)
        val vault = object : HistoryVault by FakeVault(earlier(clock, HistoryMetric.Posts, 70.minutes, 7)) {
            val inner = MutableStateFlow(HistoryGeneration(0, 0))
            override val generation: StateFlow<HistoryGeneration> = inner
            override suspend fun load(): HistorySnapshot? {
                val loaded = earlier(clock, HistoryMetric.Posts, 70.minutes, 7)
                inner.value = HistoryGeneration(1, 1)
                return loaded
            }
        }
        val rig = Rig(testScheduler, vault)
        rig.open()
        rig.advance(1.minutes)

        assertTrue(rig.history.snapshot().fine.none { it.value == 7 })
        rig.session.close()
    }

    @Test
    fun theDemoHasNoVaultAndWritesNothing() = runTest {
        val rig = Rig(testScheduler, HistoryVault.None)
        rig.open()
        rig.advance(30.minutes)
        rig.session.close()
        assertTrue(rig.history.cellCount() > 0, "it still collects in memory")
    }

    @Test
    fun aRestartDoesNotCountTheSameItemsTwice() = runTest {
        val vault = FakeVault()
        fun feedPosts(rig: Rig) {
            rig.fetcher.write = { source, now, feed ->
                when (source) {
                    LiveSource.Posts -> if (feed.posts.value.updatedAt == null) {
                        val items = listOf(40.minutes, 30.minutes, 20.minutes).mapIndexed { i, age -> post("p$i", TestEpoch - age) }.sortedByDescending { it.at }
                        feed.posts(LiveBatch(items, now, baseline = true))
                    } else {
                        feed.posts(LiveBatch(emptyList(), now))
                    }
                    else -> FakeFetcher.defaultWrite(source, now, feed)
                }
            }
        }
        val first = Rig(testScheduler, vault)
        feedPosts(first)
        first.open()
        first.advance(1.minutes)
        first.session.close()
        first.scheduler.runCurrent()
        val counted = vault.stored!!.hourly.filter { it.metric == HistoryMetric.Posts.id }.sumOf { it.value }
        assertEquals(3, counted)

        val second = Rig(testScheduler, vault)
        feedPosts(second)
        second.open()
        second.advance(1.minutes)
        second.session.close()
        second.scheduler.runCurrent()

        assertEquals(3, vault.stored!!.hourly.filter { it.metric == HistoryMetric.Posts.id }.sumOf { it.value }, "the second run raised the same buckets instead of adding to them")
        assertEquals(3, vault.stored!!.coarse.filter { it.metric == HistoryMetric.Posts.id }.sumOf { it.value })
    }
}
