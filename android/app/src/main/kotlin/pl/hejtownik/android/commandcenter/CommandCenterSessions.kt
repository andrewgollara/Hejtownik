package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.source.HejtoLiveFetcher
import pl.hejtownik.core.livewatch.source.LiveFeed
import pl.hejtownik.core.livewatch.source.LiveReads
import java.time.Instant as JavaInstant
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Instant

fun interface CommandCenterSessions {
    fun open(profile: LiveProfile): CommandCenterSession
}

internal fun localDayOf(at: Instant): Long =
    JavaInstant.ofEpochMilli(at.toEpochMilliseconds()).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

class LiveCommandCenterSessions(
    private val reads: LiveReads,
    private val clock: Clock,
    private val refreshSession: suspend () -> Boolean,
    private val onBaseForbidden: () -> Unit,
    private val routeSlow: StateFlow<Boolean>,
    private val logger: CoreLogger = CoreLogger.None,
    private val vault: HistoryVault = HistoryVault.None,
    private val watch: WatchControls? = null,
    private val staffNames: () -> Boolean = { false },
    private val account: () -> String? = { null },
    private val usage: RequestUsageMemory = RequestUsageMemory(),
    private val dispatcher: () -> CoroutineDispatcher = ::singleThread,
) : CommandCenterSessions {
    @OptIn(ExperimentalCoroutinesApi::class)
    override fun open(profile: LiveProfile): CommandCenterSession {
        val feed = LiveFeed(postCapacity = PulseLimits.POST_CAPACITY, commentCapacity = PulseLimits.COMMENT_CAPACITY)
        val hits = watch?.hitsWatch(clock)
        val owner = account()
        val gate = MutableStateFlow(false)
        return CommandCenterSession(
            fetcher = HejtoLiveFetcher(reads, feed, clock, scan = hits, logger = logger, staffNames = staffNames, mayContinue = { gate.value }),
            feed = feed,
            history = LiveHistory(clock),
            clock = clock,
            dispatcher = dispatcher(),
            dayOf = ::localDayOf,
            profile = profile,
            refreshSession = refreshSession,
            onBaseForbidden = onBaseForbidden,
            routeSlow = routeSlow,
            vault = vault,
            hits = hits,
            watch = watch,
            restoredUsage = usage.restoreFor(owner),
            onUsage = { usage.keep(owner, it) },
            gate = gate,
        )
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
private fun singleThread(): CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)
