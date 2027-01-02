package pl.hejtownik.core.bridge

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import pl.hejtownik.core.livewatch.DayUsage
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.FetchOutcome
import pl.hejtownik.core.livewatch.Freshness
import pl.hejtownik.core.livewatch.LiveFetcher
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LivePlacement
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveScheduler
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.LiveStatus
import pl.hejtownik.core.livewatch.LiveTier
import pl.hejtownik.core.livewatch.RefreshResult
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.freshness
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant


object BridgeLiveNone {
    const val VALUE: Long = -1L

    const val REQUESTS: Int = -1
}

enum class BridgeFetchKind { Success, Unauthorized, Forbidden, RateLimited, Unavailable, BadShape }

class BridgeFetchOutcome(
    val kind: BridgeFetchKind,
    val newItems: Int,
    val retryAfterMillis: Long,
    val offline: Boolean,
    val requests: Int,
)

interface BridgeLiveHost {
    suspend fun fetch(source: LiveSource): BridgeFetchOutcome

    suspend fun refreshSession()

    fun onBaseForbidden()

    fun localDay(epochMillis: Long): Long
}

class BridgeLiveConfig {
    var profile: LiveProfile = LiveProfile.Zwykly

    var restoredUsageDay: Long = BridgeLiveNone.VALUE
    var restoredUsageCount: Int = 0
}

enum class BridgeAvailabilityKind { Active, Hidden, Disabled, Parked }

class BridgeSourceStatus(
    val source: LiveSource,
    val lastSuccessAtMillis: Long,
    val nextTickAtMillis: Long,
    val consecutiveFailures: Int,
    val lastFailure: FailureKind?,
    val intervalMillis: Long,
    val availability: BridgeAvailabilityKind,
    val parkedUntilMillis: Long,
)

class BridgeLiveStatus(
    val phase: LivePhase,
    val tier: LiveTier,
    val profile: LiveProfile,
    val routeSlow: Boolean,
    val day: Long,
    val usedToday: Int,
    val dayCap: Int,
    val dayCapReached: Boolean,
    val rateLimited: Boolean,
    val sources: List<BridgeSourceStatus>,
)

object BridgeLive {
    fun freshness(status: BridgeLiveStatus, nowMillis: Long): Freshness =
        freshness(status.toCore(), Instant.fromEpochMilliseconds(nowMillis))
}

class BridgeLiveScheduler internal constructor(
    config: BridgeLiveConfig,
    host: BridgeLiveHost,
    private val scope: CoroutineScope,
    clock: Clock = Clock.System,
    random: () -> Double = { Random.nextDouble() },
) {
    private val gate = MutableStateFlow(false)
    private val routeSlow = MutableStateFlow(false)
    private var job: Job? = null

    private val scheduler = LiveScheduler(
        fetcher = LiveFetcher { source -> guarded { host.fetch(source).toCore() } ?: FetchOutcome.Unavailable(offline = false) },
        clock = clock,
        gate = gate,
        dayOf = { host.localDay(it.toEpochMilliseconds()) },
        profile = config.profile,
        random = random,
        routeSlow = routeSlow,
        refreshSession = { guarded { host.refreshSession() } },
        onBaseForbidden = { host.onBaseForbidden() },
        restoredUsage = config.restoredUsageDay.takeIf { it >= 0 }?.let { DayUsage(it, config.restoredUsageCount) },
    )

    val isRunning: Boolean get() = job?.isActive == true

    fun start() {
        if (isRunning) return
        val previous = job
        job = scope.launch {
            previous?.join()
            scheduler.run()
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun setGateOpen(open: Boolean) {
        gate.value = open
    }

    fun setRouteSlow(slow: Boolean) {
        routeSlow.value = slow
    }

    fun setProfile(profile: LiveProfile) = scheduler.setProfile(profile)

    fun setDayCap(cap: Int) = scheduler.setDayCap(cap)

    fun clearDayCap() = scheduler.setDayCap(null)

    fun setPlacement(placement: LivePlacement) = scheduler.setPlacement(placement)

    fun setEnabled(sources: List<LiveSource>) = scheduler.setEnabled(sources.toSet())

    fun pause() = scheduler.pause()

    fun resume() = scheduler.resume()

    fun touch() = scheduler.touch()

    fun hint(source: LiveSource) = scheduler.hint(source)

    fun refreshNow(): RefreshResult = scheduler.refreshNow()

    fun sessionRenewed() = scheduler.sessionRenewed()

    fun status(): BridgeLiveStatus = scheduler.status.value.toBridge()

    fun observeStatus(onChange: (BridgeLiveStatus) -> Unit): BridgeSubscription =
        BridgeSubscription(scope.launch { scheduler.status.collect { onChange(it.toBridge()) } })

    private suspend fun <T> guarded(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

internal fun BridgeFetchOutcome.toCore(): FetchOutcome {
    val made = requests.takeIf { it >= 0 }
    return when (kind) {
        BridgeFetchKind.Success -> FetchOutcome.Success(newItems.coerceAtLeast(0), made)
        BridgeFetchKind.Unauthorized -> FetchOutcome.Unauthorized(made)
        BridgeFetchKind.Forbidden -> FetchOutcome.Forbidden(made)
        BridgeFetchKind.RateLimited -> FetchOutcome.RateLimited(retryAfterMillis.takeIf { it >= 0 }?.milliseconds, made)
        BridgeFetchKind.Unavailable -> FetchOutcome.Unavailable(offline, made)
        BridgeFetchKind.BadShape -> FetchOutcome.BadShape(made)
    }
}

internal fun LiveStatus.toBridge(): BridgeLiveStatus = BridgeLiveStatus(
    phase, tier, profile, routeSlow, day, usedToday, dayCap, dayCapReached, rateLimited,
    sources.map { (source, state) -> state.toBridge(source) },
)

private fun SourceStatus.toBridge(source: LiveSource): BridgeSourceStatus {
    val parked = availability as? SourceAvailability.Parked
    return BridgeSourceStatus(
        source = source,
        lastSuccessAtMillis = lastSuccessAt.toMillis(),
        nextTickAtMillis = nextTickAt.toMillis(),
        consecutiveFailures = consecutiveFailures,
        lastFailure = lastFailure,
        intervalMillis = interval.inWholeMilliseconds,
        availability = when (availability) {
            SourceAvailability.Active -> BridgeAvailabilityKind.Active
            SourceAvailability.Hidden -> BridgeAvailabilityKind.Hidden
            SourceAvailability.Disabled -> BridgeAvailabilityKind.Disabled
            is SourceAvailability.Parked -> BridgeAvailabilityKind.Parked
        },
        parkedUntilMillis = parked?.until.toMillis(),
    )
}

internal fun BridgeLiveStatus.toCore(): LiveStatus = LiveStatus(
    phase, tier, profile, routeSlow, day, usedToday, dayCap, dayCapReached, rateLimited,
    sources.associate { it.source to it.toCore() },
)

private fun BridgeSourceStatus.toCore(): SourceStatus = SourceStatus(
    lastSuccessAt = lastSuccessAtMillis.toInstantOrNull(),
    nextTickAt = nextTickAtMillis.toInstantOrNull(),
    consecutiveFailures = consecutiveFailures,
    lastFailure = lastFailure,
    interval = intervalMillis.milliseconds,
    availability = when (availability) {
        BridgeAvailabilityKind.Active -> SourceAvailability.Active
        BridgeAvailabilityKind.Hidden -> SourceAvailability.Hidden
        BridgeAvailabilityKind.Disabled -> SourceAvailability.Disabled
        BridgeAvailabilityKind.Parked -> SourceAvailability.Parked(Instant.fromEpochMilliseconds(parkedUntilMillis.coerceAtLeast(0)))
    },
)
