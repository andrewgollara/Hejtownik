package pl.hejtownik.android.automation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import pl.hejtownik.core.auth.SessionState
import pl.hejtownik.core.automation.AutomationStep
import pl.hejtownik.core.automation.QuestAutomationEngine
import pl.hejtownik.core.automation.QuestAutomationLimits
import pl.hejtownik.core.automation.QuestAutomationRunner
import pl.hejtownik.core.automation.RunEnd
import pl.hejtownik.core.automation.StopReason
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RoutePolicy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

interface AutomationScheduler {
    fun ensureScheduled(delay: Duration)

    fun scheduleNext(delay: Duration)

    fun cancel()
}

fun interface AutomationStopper {
    suspend fun stopNow()
}

interface AutomationRunHost {
    suspend fun runInBackground(): BackgroundRun
    fun chainNext()
}

enum class BackgroundRun { NotWanted, Skipped, Done }

class QuestAutomationController(
    private val engine: QuestAutomationEngine,
    private val runner: QuestAutomationRunner,
    private val prefs: AutomationPrefsStore,
    private val eliteUnlocked: StateFlow<Boolean>,
    private val sessions: Flow<SessionState>,
    private val foreground: StateFlow<Boolean>,
    private val scheduler: AutomationScheduler,
    private val notifier: AutomationNotifier,
    private val notificationsAllowed: () -> Boolean,
    private val route: RoutePolicy,
    private val scope: CoroutineScope,
    private val sleep: suspend (Duration) -> Unit = { delay(it) },
) : AutomationStopper, AutomationRunHost {
    private val wanted: Flow<Boolean> = combine(prefs.state, eliteUnlocked) { p, unlocked -> p.settings(unlocked).enabled }.distinctUntilChanged()
    private val loggedIn: Flow<Boolean> = sessions.filter { it !is SessionState.Unknown }.map { it is SessionState.LoggedIn }.distinctUntilChanged()

    private fun wantedNow(): Boolean = prefs.state.value.settings(eliteUnlocked.value).enabled

    fun start(): Job = scope.launch {

        launch {
            sessions.filter { it is SessionState.LoggedOut }.collect {
                if (prefs.state.value.enabled) switchOff()

                if (prefs.state.value.consented) prefs.update { p -> p.copy(consented = false) }
            }
        }

        launch { eliteUnlocked.filter { !it }.collect { if (prefs.state.value.enabled) switchOff() } }
        launch {
            combine(wanted, loggedIn) { on, user -> on && user }.distinctUntilChanged().collect { plan ->
                if (plan) {
                    scheduler.ensureScheduled(FIRST_RUN_DELAY)
                } else {
                    scheduler.cancel()
                    notifier.cancelRunning()
                }
            }
        }
        launch {

            combine(wanted, loggedIn, foreground, prefs.state) { on, user, front, p -> if (on && user && front) p else null }.distinctUntilChanged().collectLatest { p ->
                if (p != null) foregroundLoop()
            }
        }
    }

    private suspend fun foregroundLoop() {
        try {
            while (true) {
                val end = runner.run(active = { wantedNow() && foreground.value }, sleep = sleep)
                if (!handle(end)) return
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

            switchOff()
            notifier.stopped(StopReason.Refused)
        }
    }

    private suspend fun handle(end: RunEnd): Boolean = when (val outcome = end.outcome) {
        is AutomationStep.Stopped -> {
            stoppedBy(outcome)
            false
        }
        AutomationStep.Off, AutomationStep.Inactive -> false
        is AutomationStep.Idle -> {
            sleep(outcome.recheckIn)
            true
        }
        is AutomationStep.Waiting -> {
            sleep(outcome.retryIn)
            true
        }
        AutomationStep.Busy -> {
            sleep(BUSY_WAIT)
            true
        }
        is AutomationStep.Acted -> true
    }

    private suspend fun stoppedBy(stop: AutomationStep.Stopped) {
        switchOff()
        notifier.stopped(stop.reason)
    }

    private fun switchOff() {
        prefs.update { it.copy(enabled = false) }
        scheduler.cancel()
        notifier.cancelRunning()
    }

    override suspend fun stopNow() {
        switchOff()
        withContext(NonCancellable) { engine.stopManually() }
    }

    fun requestStop() {
        switchOff()
        scope.launch(NonCancellable) { engine.stopManually() }
    }

    override suspend fun runInBackground(): BackgroundRun {
        if (!wantedNow()) return BackgroundRun.NotWanted

        if (foreground.value || !notificationsAllowed()) return BackgroundRun.Skipped
        try {
            route.check()
        } catch (_: RouteBlockedException) {
            return BackgroundRun.Skipped
        }

        if (!notifier.running()) return BackgroundRun.Skipped
        if (!engine.claimWorkRun()) {
            notifier.cancelRunning()
            return BackgroundRun.Skipped
        }
        try {
            val end = runner.run(active = { wantedNow() && !foreground.value }, sleep = sleep, budget = QuestAutomationLimits.WORK_RUN_BUDGET)
            (end.outcome as? AutomationStep.Stopped)?.let { stoppedBy(it) }
        } finally {
            notifier.cancelRunning()
        }
        return BackgroundRun.Done
    }

    override fun chainNext() {
        if (wantedNow()) scheduler.scheduleNext(NEXT_RUN_DELAY)
    }

    companion object {
        val FIRST_RUN_DELAY: Duration = 30.minutes

        val NEXT_RUN_DELAY: Duration = 6.hours
        private val BUSY_WAIT: Duration = 10.seconds
    }
}
