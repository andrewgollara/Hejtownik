package pl.hejtownik.core.livewatch

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

class LiveScheduler(
    private val fetcher: LiveFetcher,
    private val clock: Clock,
    private val gate: StateFlow<Boolean>,
    private val dayOf: (Instant) -> Long,
    profile: LiveProfile = LiveProfile.Zwykly,
    private val random: () -> Double = { Random.nextDouble() },
    private val routeSlow: StateFlow<Boolean> = MutableStateFlow(false),
    private val refreshSession: suspend () -> Unit = {},
    private val onBaseForbidden: () -> Unit = {},
    restoredUsage: DayUsage? = null,
) {
    private enum class Stop { SessionExpired, CapabilityLost }

    private data class Inputs(
        val profile: LiveProfile,
        val dayCapOverride: Int? = null,
        val placement: LivePlacement = LivePlacement.Front,
        val enabled: Set<LiveSource> = LiveSource.entries.toSet(),
        val paused: Boolean = false,
        val stop: Stop? = null,
        val lastItemAt: Instant? = null,
        val lastTouchAt: Instant? = null,
        val promotedAt: Instant? = null,
        val lastRefreshAt: Instant? = null,
        val forceDue: Set<LiveSource> = emptySet(),
    )

    private class SourceState(var createdAt: Instant) {
        var lastRunEnd: Instant? = null
        var lastSuccessAt: Instant? = null
        var jitter = 1.0
        var failures = 0
        var lastFailure: FailureKind? = null
        var holdUntil: Instant? = null
        var parkedUntil: Instant? = null
        var hidden = false
        var authRetried = false
        var forced = false
        var retryNow = false
    }

    private val inputs = MutableStateFlow(Inputs(profile))
    private val budget = RequestBudget(dayOf, restored = restoredUsage)
    private val states: Map<LiveSource, SourceState> = clock.now().let { start ->
        LiveSource.entries.associateWith { SourceState(start).also { state -> state.holdUntil = restoredUsage?.holdUntil?.takeIf { it > start } } }
    }
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val active = MutableStateFlow(false)
    private val authReset = MutableStateFlow(false)
    private var nextSlotAt: Instant = clock.now()
    private var globalHold: Instant? = restoredUsage?.holdUntil
    private var refreshLatch = false
    private var lastNow: Instant? = null
    private var gateWasOpen = false

    internal var beforeExecute: (() -> Unit)? = null

    private val mutableStatus = MutableStateFlow(snapshot(clock.now(), inputs.value, gate.value))
    val status: StateFlow<LiveStatus> = mutableStatus.asStateFlow()

    private val mutableUsage = MutableStateFlow(currentUsage(clock.now()))

    val usage: StateFlow<DayUsage> = mutableUsage.asStateFlow()

    private fun currentUsage(now: Instant): DayUsage = budget.usage(now).copy(holdUntil = globalHold?.takeIf { it > now })

    private fun publish(now: Instant, current: Inputs, open: Boolean) {
        mutableStatus.value = snapshot(now, current, open)
        mutableUsage.value = currentUsage(now)
    }

    fun setProfile(profile: LiveProfile) = change { copy(profile = profile) }

    fun setDayCap(cap: Int?) = change {
        copy(dayCapOverride = cap?.coerceIn(LiveCadence.MIN_DAY_CAP, LiveCadence.MAX_DAY_CAP))
    }

    fun setPlacement(placement: LivePlacement) = change { copy(placement = placement) }

    fun setEnabled(sources: Set<LiveSource>) = change { copy(enabled = sources) }

    fun pause() = change { copy(paused = true) }

    fun resume() = change { copy(paused = false) }

    fun touch() {
        val now = clock.now()
        change { copy(lastTouchAt = now) }
    }

    fun hint(source: LiveSource) {
        if (!isRunning()) return
        change { copy(forceDue = forceDue + source) }
    }

    fun refreshNow(): RefreshResult {
        if (!isRunning()) return RefreshResult.NotRunning
        val now = clock.now()
        var result = RefreshResult.Started
        inputs.update { current ->
            val last = current.lastRefreshAt
            if (last != null && now - last < LiveCadence.refreshMinGap) {
                result = RefreshResult.TooSoon
                current
            } else {
                result = RefreshResult.Started
                current.copy(lastRefreshAt = now, forceDue = LiveSource.entries.toSet())
            }
        }
        wake.trySend(Unit)
        return result
    }

    fun sessionRenewed() = change {
        if (stop == Stop.SessionExpired) {
            authReset.value = true
            copy(stop = null)
        } else {
            this
        }
    }

    fun tierNow(): LiveTier = tierAt(clock.now(), inputs.value, gate.value)

    suspend fun run() {
        check(active.compareAndSet(false, true)) { "run() is already active" }
        try {
            coroutineScope {
                launch { gate.collect { wake.trySend(Unit) } }
                launch { routeSlow.collect { wake.trySend(Unit) } }
                while (true) {
                    val now = clock.now()
                    when (val decision = decide(now)) {
                        is Decision.Run -> {
                            beforeExecute?.invoke()
                            execute(decision.source)
                        }
                        is Decision.WaitUntil -> sleep(decision.at - now)
                        Decision.Blocked -> wake.receive()
                    }
                }
            }
        } finally {
            active.value = false
        }
    }

    private sealed interface Decision {
        data class Run(val source: LiveSource) : Decision
        data class WaitUntil(val at: Instant) : Decision
        data object Blocked : Decision
    }

    private inline fun change(crossinline block: Inputs.() -> Inputs) {
        inputs.update { it.block() }
        wake.trySend(Unit)
    }

    private fun isRunning(): Boolean {
        val current = inputs.value
        return gate.value && !current.paused && current.stop == null
    }

    private suspend fun sleep(duration: Duration) {
        if (duration > Duration.ZERO) withTimeoutOrNull(duration) { wake.receive() }
    }

    private fun decide(now: Instant): Decision {
        lastNow?.let { if (now < it) shiftBack(it - now) }
        lastNow = now
        if (authReset.compareAndSet(true, false)) {
            refreshLatch = false
            states.values.forEach { it.authRetried = false }
        }

        var current = inputs.value
        val open = gate.value
        if (open && !gateWasOpen) {
            inputs.update { it.copy(lastTouchAt = now) }
            current = inputs.value
        }
        gateWasOpen = open
        val running = open && !current.paused && current.stop == null

        if (current.forceDue.isNotEmpty()) {
            val requested = current.forceDue
            var applied = false
            if (running) {
                for (source in requested) {
                    val state = states.getValue(source)
                    if (source in current.enabled && canForce(state, now)) {
                        state.forced = true
                        applied = true
                    }
                }
            }
            inputs.update { it.copy(forceDue = it.forceDue - requested, promotedAt = if (applied) now else it.promotedAt) }
            current = inputs.value
        }

        publish(now, current, open)
        if (!running) return Decision.Blocked

        val tier = tierAt(now, current, open)
        val eligible = LiveSource.entries.filter { source ->
            source in current.enabled && !states.getValue(source).hidden && !(tier == LiveTier.Shadow && source.skippedInShadow)
        }
        if (eligible.isEmpty()) return Decision.Blocked

        val dues = eligible.associateWith { dueOf(it, states.getValue(it), tier, current, now) }
        val due = eligible.filter { dues.getValue(it) <= now }
        if (due.isEmpty()) return Decision.WaitUntil(dues.values.min())

        val next = due.minWith(compareBy<LiveSource> { it.kind.ordinal }.thenBy { dues.getValue(it) }.thenBy { it.ordinal })
        val spacingReady = minOf(nextSlotAt, now + LiveCadence.minSpacing + LiveCadence.spacingJitter)
        val budgetReady = budget.earliestStart(now, next.requestCost, current.profile.perMinute(tier))
        val start = maxOf(spacingReady, budgetReady)
        return if (start > now) Decision.WaitUntil(start) else Decision.Run(next)
    }

    private fun canForce(state: SourceState, now: Instant): Boolean =
        !state.hidden && state.failures == 0 &&
            (state.holdUntil?.let { it <= now } ?: true) &&
            (state.parkedUntil?.let { it <= now } ?: true) &&
            (globalHold?.let { it <= now } ?: true)

    private fun dueOf(source: LiveSource, state: SourceState, tier: LiveTier, current: Inputs, now: Instant): Instant {
        if (state.forced || state.retryNow) return now
        val last = state.lastRunEnd ?: return state.holdUntil?.let { maxOf(state.createdAt, it) } ?: state.createdAt

        state.parkedUntil?.takeIf { it > now }?.let { return it }
        val base = LiveCadence.interval(source, effectiveTier(tier), current.profile, routeSlow.value)
        var delay = base * state.jitter
        if (state.failures > 0) {
            val steps = minOf(state.failures, LiveCadence.MAX_BACKOFF_STEPS)
            delay = maxOf(delay, minOf(base * (state.jitter * (1 shl steps)), LiveCadence.backoffMax))
        }
        var due = last + delay
        state.holdUntil?.let { due = maxOf(due, it) }
        return due
    }

    private fun effectiveTier(tier: LiveTier): LiveTier = if (tier == LiveTier.Paused) LiveTier.Idle else tier

    private fun shiftBack(delta: Duration) {
        for (state in states.values) {
            state.createdAt -= delta
            state.lastRunEnd = state.lastRunEnd?.minus(delta)
            state.lastSuccessAt = state.lastSuccessAt?.minus(delta)
            state.holdUntil = state.holdUntil?.minus(delta)
            state.parkedUntil = state.parkedUntil?.minus(delta)
        }
        nextSlotAt -= delta
        globalHold = globalHold?.minus(delta)
        budget.shiftBack(delta)
        inputs.update {
            it.copy(
                lastItemAt = it.lastItemAt?.minus(delta),
                lastTouchAt = it.lastTouchAt?.minus(delta),
                promotedAt = it.promotedAt?.minus(delta),
                lastRefreshAt = it.lastRefreshAt?.minus(delta),
            )
        }
    }

    private suspend fun execute(source: LiveSource) {
        val open = gate.value
        val current = inputs.value
        if (!open || current.paused || current.stop != null) return
        val state = states.getValue(source)
        state.forced = false
        state.retryNow = false
        budget.record(clock.now(), source.requestCost)
        val outcome = try {
            fetcher.fetch(source)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            FetchOutcome.Unavailable()
        }
        val end = clock.now()
        outcome.requests?.let { budget.reconcile(it - source.requestCost) }
        nextSlotAt = end + LiveCadence.minSpacing + LiveCadence.spacingJitter * random()
        state.lastRunEnd = end
        state.jitter = LiveCadence.JITTER_MIN + random().coerceIn(0.0, 1.0) * (LiveCadence.JITTER_MAX - LiveCadence.JITTER_MIN)
        apply(source, state, outcome, end)
        publish(end, inputs.value, gate.value)
    }

    private suspend fun apply(source: LiveSource, state: SourceState, outcome: FetchOutcome, end: Instant) {
        when (outcome) {
            is FetchOutcome.Success -> {
                states.values.forEach { it.authRetried = false }
                refreshLatch = false
                state.failures = 0
                state.lastFailure = null
                state.parkedUntil = null
                state.holdUntil = null
                state.lastSuccessAt = end
                if (outcome.newItems > 0 && source.kind != SourceKind.Counter) inputs.update { it.copy(lastItemAt = end) }
            }
            is FetchOutcome.Unauthorized -> {
                if (state.authRetried) {
                    inputs.update { it.copy(stop = Stop.SessionExpired) }
                } else {
                    state.authRetried = true
                    state.retryNow = true
                    if (!refreshLatch) {
                        refreshLatch = true
                        try {
                            refreshSession()
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                        }
                    }
                }
            }
            is FetchOutcome.Forbidden -> {
                if (source.isBase) {
                    inputs.update { it.copy(stop = Stop.CapabilityLost) }
                    try {
                        onBaseForbidden()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                    }
                } else {
                    state.hidden = true
                }
            }
            is FetchOutcome.RateLimited -> {
                budget.penalize(end)
                state.failures++
                state.lastFailure = FailureKind.RateLimited
                outcome.retryAfter?.let { hint ->
                    val floor = end + minOf(hint.coerceAtLeastZero(), LiveCadence.retryAfterMax)
                    state.holdUntil = floor
                    globalHold = globalHold?.let { maxOf(it, floor) } ?: floor
                }
            }
            is FetchOutcome.Unavailable -> {
                state.failures++
                state.lastFailure = if (outcome.offline) FailureKind.Offline else FailureKind.ServerError
            }
            is FetchOutcome.BadShape -> {
                state.parkedUntil = end + LiveCadence.parkFor
                state.lastFailure = FailureKind.BadShape
            }
        }
    }

    private fun dayCapOf(current: Inputs): Int = current.dayCapOverride ?: current.profile.dayCap

    private fun tierAt(now: Instant, current: Inputs, open: Boolean): LiveTier {
        if (!open || current.paused || current.stop != null) return LiveTier.Paused
        if (current.placement == LivePlacement.Shadow) return LiveTier.Shadow
        val tier = activityTier(now, current)
        val capped = budget.usedToday(now) >= dayCapOf(current)
        return if (capped && (tier == LiveTier.Hot || tier == LiveTier.Warm)) LiveTier.Idle else tier
    }

    private fun activityTier(now: Instant, current: Inputs): LiveTier {
        val sinceItem = current.lastItemAt?.let { (now - it).coerceAtLeastZero() }
        val sinceTouch = current.lastTouchAt?.let { (now - it).coerceAtLeastZero() }
        val sincePromotion = current.promotedAt?.let { (now - it).coerceAtLeastZero() }
        if ((sinceItem != null && sinceItem < LiveCadence.hotAfterItem) ||
            (sinceTouch != null && sinceTouch < LiveCadence.hotAfterTouch) ||
            (sincePromotion != null && sincePromotion < LiveCadence.hotAfterItem)
        ) {
            return LiveTier.Hot
        }
        val quiet = listOfNotNull(sinceItem, sinceTouch, sincePromotion).minOrNull() ?: Duration.INFINITE
        return if (quiet < LiveCadence.warmUntil) LiveTier.Warm else LiveTier.Idle
    }

    private fun snapshot(now: Instant, current: Inputs, open: Boolean): LiveStatus {
        val phase = when {
            current.stop == Stop.CapabilityLost -> LivePhase.CapabilityLost
            current.stop == Stop.SessionExpired -> LivePhase.SessionExpired
            current.paused -> LivePhase.Paused
            !open -> LivePhase.GateClosed
            else -> LivePhase.Running
        }
        val tier = tierAt(now, current, open)
        val cap = dayCapOf(current)
        val used = budget.usedToday(now)
        val slow = routeSlow.value
        return LiveStatus(
            phase = phase,
            tier = tier,
            profile = current.profile,
            routeSlow = slow,
            day = dayOf(now),
            usedToday = used,
            dayCap = cap,
            dayCapReached = used >= cap,
            rateLimited = budget.penalized(now),
            sources = states.mapValues { (source, state) ->
                val availability = when {
                    state.hidden -> SourceAvailability.Hidden
                    source !in current.enabled -> SourceAvailability.Disabled
                    state.parkedUntil != null && state.parkedUntil!! > now -> SourceAvailability.Parked(state.parkedUntil!!)
                    else -> SourceAvailability.Active
                }
                SourceStatus(
                    lastSuccessAt = state.lastSuccessAt,
                    nextTickAt = if (availability == SourceAvailability.Hidden || availability == SourceAvailability.Disabled) null else dueOf(source, state, tier, current, now),
                    consecutiveFailures = state.failures,
                    lastFailure = state.lastFailure,
                    interval = LiveCadence.interval(source, effectiveTier(tier), current.profile, slow),
                    availability = availability,
                )
            },
        )
    }
}
