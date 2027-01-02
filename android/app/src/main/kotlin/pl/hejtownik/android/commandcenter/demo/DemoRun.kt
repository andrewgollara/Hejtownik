package pl.hejtownik.android.commandcenter.demo

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.hejtownik.android.commandcenter.CommandCenterSession
import pl.hejtownik.android.commandcenter.PulseLimits
import pl.hejtownik.android.commandcenter.hitsWatch
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.livewatch.demo.DemoHistory
import pl.hejtownik.core.livewatch.demo.DemoLiveFetcher
import pl.hejtownik.core.livewatch.demo.DemoWatchList
import pl.hejtownik.core.livewatch.demo.DemoPhase
import pl.hejtownik.core.livewatch.source.LiveFeed
import kotlin.time.Clock

class DemoRun internal constructor(
    val session: CommandCenterSession,
    val phase: StateFlow<DemoPhase>,
    val clock: Clock,
    initialProfile: LiveProfile,
    private val setSpeed: (Boolean) -> Unit,
    private val closeTime: () -> Unit,
) {
    private var profile: LiveProfile = initialProfile
    private val fastState = MutableStateFlow(false)
    val fast: StateFlow<Boolean> = fastState.asStateFlow()

    fun setFast(on: Boolean) {
        if (fastState.value == on) return
        fastState.value = on
        setSpeed(on)
        session.setProfile(profile)
    }

    fun setProfile(value: LiveProfile) {
        profile = value
        session.setProfile(value)
    }

    fun close() {
        session.close()
        closeTime()
    }
}

fun interface DemoRuns {
    fun start(profile: LiveProfile): DemoRun
}

class SyntheticDemoRuns : DemoRuns {
    override fun start(profile: LiveProfile): DemoRun {
        val time = DemoTime()
        return buildDemoRun(profile, time, time.dispatcher, setSpeed = time::setFast, onClose = time::close)
    }
}

internal fun buildDemoRun(
    profile: LiveProfile,
    clock: Clock,
    dispatcher: CoroutineDispatcher,
    setSpeed: (Boolean) -> Unit = {},
    onClose: () -> Unit = {},
): DemoRun {
    val feed = LiveFeed(postCapacity = PulseLimits.POST_CAPACITY, commentCapacity = PulseLimits.COMMENT_CAPACITY)
    val watch = DemoWatchControls(clock, DemoWatchList.entries)
    val hits = watch.hitsWatch(clock)
    val fetcher = DemoLiveFetcher(clock = clock, sink = feed, scan = hits)
    val history = LiveHistory(clock)
    history.restore(DemoHistory.snapshot(clock.now()))
    DemoHistory.fillRecent(history, clock.now())
    val session = CommandCenterSession(
        fetcher = fetcher,
        feed = feed,
        history = history,
        clock = clock,
        dispatcher = dispatcher,
        dayOf = fetcher::dayOf,
        profile = profile,
        refreshSession = { fetcher.sessionRenewable.value },
        hits = hits,
        watch = watch,
    )
    return DemoRun(session, fetcher.phase, clock, profile, setSpeed, onClose)
}
