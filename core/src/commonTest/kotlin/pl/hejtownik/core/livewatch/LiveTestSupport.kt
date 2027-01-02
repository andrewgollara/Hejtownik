package pl.hejtownik.core.livewatch

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal val TestEpoch: Instant = Instant.fromEpochMilliseconds(20_726L * 86_400_000L)

internal val utcDayOf: (Instant) -> Long = { it.toEpochMilliseconds() / 86_400_000L }

@OptIn(ExperimentalCoroutinesApi::class)
internal class VirtualClock(private val scheduler: TestCoroutineScheduler) : Clock {
    var offset: Duration = Duration.ZERO
    override fun now(): Instant = TestEpoch + scheduler.currentTime.milliseconds + offset
}

internal class FakeFetcher(private val clock: Clock) : LiveFetcher {
    class Call(val source: LiveSource, val at: Instant)

    val calls = mutableListOf<Call>()
    var latency: Duration = Duration.ZERO
    var script: (source: LiveSource, nth: Int) -> FetchOutcome = { source, _ ->
        FetchOutcome.Success(newItems = if (source.kind == SourceKind.Counter) 0 else 1)
    }

    override suspend fun fetch(source: LiveSource): FetchOutcome {
        val nth = calls.count { it.source == source }
        calls += Call(source, clock.now())
        if (latency > Duration.ZERO) delay(latency)
        return script(source, nth)
    }

    fun to(source: LiveSource): List<Call> = calls.filter { it.source == source }

    fun requests(from: Instant = TestEpoch, until: Instant = TestEpoch + 3650.days): Int =
        calls.filter { it.at >= from && it.at < until }.sumOf { it.source.requestCost }

    fun busiestMinute(from: Instant = TestEpoch, until: Instant = TestEpoch + 3650.days): Int =
        calls.filter { it.at >= from && it.at < until }.maxOfOrNull { start -> requests(start.at, start.at + 60.seconds) } ?: 0

    fun gaps(source: LiveSource): List<Duration> = to(source).zipWithNext { a, b -> b.at - a.at }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class SchedulerHarness(
    private val scope: TestScope,
    profile: LiveProfile = LiveProfile.Zwykly,
    jitter: () -> Double = Random(7)::nextDouble,
    open: Boolean = true,
    restoredUsage: DayUsage? = null,
) {
    val clock = VirtualClock(scope.testScheduler)
    val gate = MutableStateFlow(open)
    val fetcher = FakeFetcher(clock)
    var refreshCalls = 0
    var baseForbidden = 0
    val routeSlow = MutableStateFlow(false)

    val scheduler = LiveScheduler(
        fetcher = fetcher,
        clock = clock,
        gate = gate,
        dayOf = utcDayOf,
        profile = profile,
        random = jitter,
        routeSlow = routeSlow,
        refreshSession = { refreshCalls++ },
        onBaseForbidden = { baseForbidden++ },
        restoredUsage = restoredUsage,
    )

    fun start() {
        scope.backgroundScope.launch { scheduler.run() }
        scope.runCurrent()
    }

    fun at(offset: Duration): Instant = TestEpoch + offset

    fun now(): Instant = clock.now()

    fun advance(by: Duration) {
        scope.advanceTimeBy(by)
        scope.runCurrent()
    }

    fun advanceTo(offset: Duration) = advance(offset - (now() - TestEpoch - clock.offset))
}

internal class MemoryHistoryStore(var saved: HistorySnapshot? = null) : LiveHistoryStore {
    var clears = 0
    override suspend fun load(): HistorySnapshot? = saved
    override suspend fun save(snapshot: HistorySnapshot) {
        saved = snapshot
    }
    override suspend fun clear() {
        clears++
        saved = null
    }
}
