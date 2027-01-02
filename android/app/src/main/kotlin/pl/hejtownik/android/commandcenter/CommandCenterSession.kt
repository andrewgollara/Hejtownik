package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import pl.hejtownik.core.livewatch.DayUsage
import pl.hejtownik.core.livewatch.LiveFetcher
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.LiveScheduler
import pl.hejtownik.core.livewatch.LiveSource
import pl.hejtownik.core.livewatch.RefreshResult
import pl.hejtownik.core.livewatch.Trends
import pl.hejtownik.core.livewatch.TrendsSnapshot
import pl.hejtownik.core.livewatch.hits.WatchHits
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.source.LiveFeed
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class CommandCenterSession(
    fetcher: LiveFetcher,
    val feed: LiveFeed,
    private val history: LiveHistory,
    private val clock: Clock,
    dispatcher: CoroutineDispatcher,
    dayOf: (Instant) -> Long,
    profile: LiveProfile = LiveProfile.Zwykly,
    private val refreshSession: suspend () -> Boolean = { true },
    onBaseForbidden: () -> Unit = {},
    routeSlow: StateFlow<Boolean> = MutableStateFlow(false),
    private val vault: HistoryVault = HistoryVault.None,
    private val hits: WatchHits? = null,
    private val watch: WatchControls? = null,
    restoredUsage: DayUsage? = null,
    private val onUsage: (DayUsage) -> Unit = {},
    private val gate: MutableStateFlow<Boolean> = MutableStateFlow(false),
) {
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val userPaused = MutableStateFlow(false)
    private val refreshingSince = MutableStateFlow<Instant?>(null)
    private val recorder = PulseRecorder(history, clock)
    private val scheduler = LiveScheduler(
        fetcher = fetcher,
        clock = clock,
        gate = gate,
        dayOf = dayOf,
        profile = profile,
        routeSlow = routeSlow,
        refreshSession = { refreshSession() },
        onBaseForbidden = onBaseForbidden,
        restoredUsage = restoredUsage,
    )
    private var generation = vault.generation.value
    private var detached = false
    private var savedRevision = -1L
    private var trendsRevision = -1L
    private var trendsAt: Instant? = null
    private var trends = TrendsSnapshot.Empty
    private var spotsRevision = -1L
    private var spotsPosts = -1L
    private var spotsAt: Instant? = null
    private var spots = HotSpotsSnapshot.Empty
    private val mutableState = MutableStateFlow(compute())
    private var job: Job? = null
    private var lastTouchAt: Instant? = null
    private var lastRetryAt: Instant? = null
    @Volatile private var retrying = false

    val state: StateFlow<CommandCenterState> = mutableState.asStateFlow()

    val watchActions: WatchActions = if (hits != null && watch != null) SessionWatchActions(watch, hits, scope) else WatchActions.None

    fun start() {
        if (job != null) return
        job = scope.launch {
            restoreHistory()
            coroutineScope {
                launch { scheduler.run() }
                if (vault.persists) {
                    launch { vault.generation.collect { onGeneration(it) } }
                    launch {
                        while (true) {
                            delay(SAVE_EVERY)
                            persist()
                        }
                    }
                }
                launch { feed.reports.collect { recorder.onReports(it); publish() } }
                launch { feed.posts.collect { recorder.onPosts(it); publish() } }
                launch { feed.comments.collect { recorder.onComments(it); publish() } }
                launch { scheduler.status.collect { publish() } }
                launch { scheduler.usage.collect { keepUsage(it) } }
                if (hits != null && watch != null) {
                    launch { hits.state.collect { publish() } }
                    launch { watch.list.collect { publish() } }
                }
                launch { userPaused.collect { publish() } }
                launch { refreshingSince.collect { publish() } }
                launch {
                    gate.collectLatest { open ->
                        if (!open) return@collectLatest
                        publish()
                        while (true) {
                            delay(PUBLISH_EVERY)
                            publish()
                        }
                    }
                }
            }
        }
    }

    fun setScreenStarted(started: Boolean) {
        gate.value = started
        if (started && mutableState.value.status.phase == LivePhase.SessionExpired) retrySession()
    }

    fun togglePause() {
        val paused = !userPaused.value
        userPaused.value = paused
        if (paused) scheduler.pause() else scheduler.resume()
    }

    fun refresh(): RefreshResult {
        val result = scheduler.refreshNow()
        if (result == RefreshResult.Started) refreshingSince.value = clock.now()
        return result
    }

    fun setProfile(profile: LiveProfile) = scheduler.setProfile(profile)

    fun setDayCap(cap: Int?) = scheduler.setDayCap(cap)

    fun touch() {
        val now = clock.now()
        val last = lastTouchAt
        if (last != null && now - last < TOUCH_EVERY) return
        lastTouchAt = now
        scheduler.touch()
    }

    fun retrySession() {
        val now = clock.now()
        val last = lastRetryAt
        if (retrying || (last != null && now - last < RETRY_EVERY)) return
        lastRetryAt = now
        retrying = true
        scope.launch {
            try {
                val renewed = try {
                    refreshSession()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    false
                }
                if (renewed) scheduler.sessionRenewed()
            } finally {
                retrying = false
            }
        }
    }

    fun close() {
        gate.value = false
        job?.cancel()
        job = null
        keepUsage(scheduler.usage.value)
        if (vault.persists) {
            scope.launch {
                try {
                    persist()
                } finally {
                    scope.cancel()
                }
            }
        } else {
            scope.cancel()
        }
        feed.clear()
        hits?.close()
    }

    private fun keepUsage(usage: DayUsage) {
        if (detached || vault.generation.value.accounts != generation.accounts) return
        onUsage(usage)
    }

    private suspend fun restoreHistory() {
        if (!vault.persists) return
        val stored = vault.load() ?: return
        if (vault.generation.value == generation) history.restore(stored)
        savedRevision = history.revision
    }

    private fun onGeneration(next: HistoryGeneration) {
        if (next == generation) return
        history.clear()
        if (next.accounts != generation.accounts) detached = true else generation = next
        savedRevision = history.revision
        publish()
    }

    private suspend fun persist() {
        if (detached || history.revision == savedRevision) return
        val revision = history.revision

        if (vault.save(history.snapshot(), generation)) savedRevision = revision
    }

    private fun publish() {
        val since = refreshingSince.value
        val next = compute()
        mutableState.value = next
        if (since != null) {
            val answered = next.status.sources[LiveSource.Reports]?.lastSuccessAt?.let { it >= since } == true
            if (answered || clock.now() - since > REFRESHING_MAX) refreshingSince.value = null
        }
    }

    private fun compute(): CommandCenterState {
        val now = clock.now()
        val status = scheduler.status.value
        val watchState = if (hits != null && watch != null) WatchWidgetState.of(hits.state.value, watch.list.value, now) else WatchWidgetState.Hidden
        val pulse = PulseMetrics.compute(status, feed, history, recorder.openingTotal, PulseMetrics.CompleteFrom(recorder.postsCompleteFrom, recorder.commentsCompleteFrom), now)
        return CommandCenterState(
            status = status,
            userPaused = userPaused.value,
            refreshing = refreshingSince.value != null,
            pulse = if (watchState.presence == WatchPresence.Hidden) pulse else pulse.copy(watch = PulseTile(value = watchState.hitsLastHour)),
            trends = currentTrends(now),
            watch = watchState,
            hotThreads = HotMetrics.threads(feed, recorder.commentsCompleteFrom, now),
            hotSpots = currentSpots(now),
        )
    }

    private fun currentSpots(now: Instant): HotSpotsSnapshot {
        val at = spotsAt
        val posts = feed.posts.value.revision
        if (at == null || spotsRevision != history.revision || spotsPosts != posts || now - at >= SPOTS_EVERY) {
            spots = HotMetrics.spots(feed, history, now)
            spotsRevision = history.revision
            spotsPosts = posts
            spotsAt = now
        }
        return spots
    }

    private fun currentTrends(now: Instant): TrendsSnapshot {
        val at = trendsAt
        if (at == null || trendsRevision != history.revision || now - at >= TRENDS_EVERY) {
            trends = Trends.compute(history, now)
            trendsRevision = history.revision
            trendsAt = now
        }
        return trends
    }

    private companion object {
        val PUBLISH_EVERY: Duration = 15.seconds
        val TOUCH_EVERY: Duration = 1.seconds
        val RETRY_EVERY: Duration = 1.seconds
        val REFRESHING_MAX: Duration = 6.seconds
        val SAVE_EVERY: Duration = 60.seconds
        val TRENDS_EVERY: Duration = 60.seconds
        val SPOTS_EVERY: Duration = 60.seconds
    }
}
