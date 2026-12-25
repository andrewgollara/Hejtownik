package pl.hejtownik.core.automation

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.auth.LoginError
import pl.hejtownik.core.model.QuestStatus
import pl.hejtownik.core.model.UserQuest
import pl.hejtownik.core.repo.QuestOffer
import pl.hejtownik.core.repo.QuestPlan
import pl.hejtownik.core.route.RouteBlockedException
import pl.hejtownik.core.route.RoutePolicy
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class QuestAutomationEngine(
    private val api: QuestAutomationApi,
    private val store: QuestAutomationStore,
    private val settings: () -> AutomationSettings,
    private val account: suspend () -> String?,
    private val route: RoutePolicy,
    private val clock: Clock,
    private val random: Random,
) {
    private val mutex = Mutex()

    suspend fun step(): AutomationStep {
        if (!mutex.tryLock()) return AutomationStep.Busy
        try {
            return stepLocked()
        } finally {
            mutex.unlock()
        }
    }

    suspend fun claimWorkRun(): Boolean = mutex.withLock {
        val user = account() ?: return@withLock false
        val now = clock.now()
        val state = loadFor(user).pruned(now)
        if (state.workRuns.size >= QuestAutomationLimits.MAX_WORK_RUNS_PER_DAY) return@withLock false
        store.save(state.copy(workRuns = state.workRuns + now))
        true
    }

    suspend fun stopManually() = mutex.withLock {
        val state = store.load()
        store.save(state.copy(lastStop = StopRecord(StopReason.Manual, clock.now()), pending = null))
    }

    private suspend fun loadFor(user: String): AutomationState {
        var loaded = store.load()
        if (loaded.damaged) {
            val now = clock.now()
            loaded = AutomationState(stoppedUntil = now + QuestAutomationLimits.STOP_DURATION, lastStop = StopRecord(StopReason.StateLost, now))
            store.save(loaded)
        }
        if (loaded.account == user) return loaded
        return AutomationState(
            account = user,
            stoppedUntil = loaded.stoppedUntil,
            lastStop = loaded.lastStop,
            actions = loaded.actions,
            workRuns = loaded.workRuns,
            nextActionAt = loaded.nextActionAt,
        )
    }

    private suspend fun stepLocked(): AutomationStep {
        val cfg = settings()
        if (!cfg.enabled) return AutomationStep.Off
        val user = account() ?: return AutomationStep.Off
        val now = clock.now()
        var state = loadFor(user)

        state.stoppedUntil?.takeIf { it > now }?.let { return AutomationStep.Stopped(state.lastStop?.reason ?: StopReason.Forbidden, it) }
        try {
            route.check()
        } catch (_: RouteBlockedException) {
            return AutomationStep.Waiting(WaitReason.RouteBlocked, QuestAutomationLimits.ROUTE_RECHECK)
        }

        state = state.pruned(now)
        state.pending?.let {
            state = resolvePending(state, it)
            store.save(state)
        }

        state.nextActionAt?.takeIf { it > now }?.let { return AutomationStep.Waiting(WaitReason.Gap, it - now) }
        val dayWait = state.waitForRoom(now, 24.hours, QuestAutomationLimits.MAX_PER_DAY)
        if (dayWait > Duration.ZERO) return AutomationStep.Waiting(WaitReason.DailyCap, dayWait)
        val hourWait = state.waitForRoom(now, 1.hours, QuestAutomationLimits.MAX_PER_HOUR)
        if (hourWait > Duration.ZERO) return AutomationStep.Waiting(WaitReason.HourlyCap, hourWait)

        val before = when (val read = api.quests()) {
            is ApiResult.Ok -> read.value
            is ApiResult.Err -> return failed(read, state, now)
        }
        val running = QuestPlan.current(before, now) ?: return nothingRunning(cfg, state, before, now)
        return runningQuest(cfg, state, running, now)
    }

    private fun resolvePending(state: AutomationState, pending: PendingAction): AutomationState = when (pending.kind) {
        AutomationKind.Start -> state.copy(pending = null, startRetryAt = pending.at + QuestAutomationLimits.START_RETRY)
        else -> (pending.target?.let { state.remembering(it) } ?: state).copy(pending = null)
    }



    private suspend fun nothingRunning(cfg: AutomationSettings, state: AutomationState, quests: List<UserQuest>, now: Instant): AutomationStep {

        val why = if (QuestPlan.newest(quests)?.status == QuestStatus.Completed) IdleReason.QuestComplete else IdleReason.NoQuest
        if (!cfg.start) return idle(why, QuestAutomationLimits.IDLE_RECHECK)
        when (val offer = QuestPlan.offer(quests, now)) {
            is QuestOffer.At -> return idle(why, (offer.at - now + 1.minutes).coerceIn(1.minutes, QuestAutomationLimits.IDLE_RECHECK))
            QuestOffer.Running -> return idle(why, QuestAutomationLimits.IDLE_RECHECK)
            QuestOffer.Now -> Unit
        }
        state.startRetryAt?.takeIf { it > now }?.let { return idle(IdleReason.StartPending, (it - now).coerceAtLeast(1.minutes)) }

        val gap = nextGap()
        val begun = state.copy(
            actions = state.actions + now,
            nextActionAt = now + gap,
            pending = PendingAction(AutomationKind.Start, null, now),
            startRetryAt = now + QuestAutomationLimits.START_RETRY,
        )
        store.save(begun)
        if (!settings().enabled) {
            store.save(begun.copy(pending = null, actions = state.actions, startRetryAt = state.startRetryAt))
            return AutomationStep.Off
        }
        return when (val result = api.startQuest()) {
            is ApiResult.Ok -> {
                val done = begun.copy(pending = null, transientFailures = 0, refusals = 0, nextActionAt = clock.now() + gap)
                store.save(done)
                readAfter(done, null, now)?.let { return it }
                AutomationStep.Acted(AutomationKind.Start, gap)
            }
            is ApiResult.Err -> when (result.error) {

                ApiError.Conflict -> if (hintOf(result) == null) acted(begun.copy(pending = null), AutomationKind.Start, gap) else failed(result, begun, now)
                else -> failed(result, begun, now)
            }
        }
    }



    private suspend fun runningQuest(cfg: AutomationSettings, state: AutomationState, quest: UserQuest, now: Instant): AutomationStep {
        val task = QuestTask.of(quest)
        val kind = when (task) {
            QuestTask.GivePioruny -> if (cfg.piorun) AutomationKind.Piorun else return idle(IdleReason.KindOff, QuestAutomationLimits.IDLE_RECHECK)
            QuestTask.WriteComments -> if (cfg.comment) AutomationKind.Comment else return idle(IdleReason.KindOff, QuestAutomationLimits.IDLE_RECHECK)
            QuestTask.Other -> return idle(IdleReason.NotAutomated, QuestAutomationLimits.IDLE_RECHECK)
        }
        if (quest.threshold <= 0) return idle(IdleReason.NoThreshold, QuestAutomationLimits.IDLE_RECHECK)
        if (quest.progress >= quest.threshold) return idle(IdleReason.QuestComplete, QuestAutomationLimits.IDLE_RECHECK)

        val key = keyOf(quest)
        val memory = state.quest?.takeIf { it.key == key } ?: QuestMemory(key = key, baseline = quest.progress, lastProgress = quest.progress)
        if (memory.given >= quest.threshold - memory.baseline) return idle(IdleReason.QuestComplete, QuestAutomationLimits.IDLE_RECHECK)

        val text: String?
        if (kind == AutomationKind.Comment) {
            text = AutomationComments.pick(cfg.comments, state.lastComment, random) ?: return idle(IdleReason.NoCommentText, QuestAutomationLimits.IDLE_RECHECK)
        } else {
            text = null
        }

        val post = when (val found = findPost(state, kind)) {
            is Found.One -> found.post
            Found.None -> return idle(IdleReason.NoCandidates, QuestAutomationLimits.NO_CANDIDATES_RECHECK)
            is Found.Failed -> return failed(found.error, state, now)
        }

        val gap = nextGap()
        val begun = state.copy(
            actions = state.actions + now,
            nextActionAt = now + gap,
            pending = PendingAction(kind, post.slug, now),
            quest = memory,
            lastComment = text ?: state.lastComment,
        )
        store.save(begun)

        if (!settings().enabled) {
            store.save(begun.copy(pending = null, actions = state.actions))
            return AutomationStep.Off
        }
        val result = if (kind == AutomationKind.Piorun) api.like(post.slug) else api.comment(post.slug, checkNotNull(text))

        val spaced = begun.copy(nextActionAt = clock.now() + gap)
        return when (result) {
            is ApiResult.Ok -> {
                val done = spaced.remembering(post.slug).copy(
                    pending = null,
                    transientFailures = 0,
                    refusals = 0,
                    quest = memory.copy(given = memory.given + 1),
                )
                store.save(done)
                readAfter(done, key, now) ?: AutomationStep.Acted(kind, gap)
            }
            is ApiResult.Err -> when (result.error) {

                ApiError.NotFound -> acted(spaced.remembering(post.slug).copy(pending = null), kind, gap)
                ApiError.Conflict -> if (hintOf(result) == null) acted(spaced.remembering(post.slug).copy(pending = null), kind, gap) else failed(result, begun, now, post.slug)
                else -> failed(result, begun, now, post.slug)
            }
        }
    }

    private suspend fun acted(state: AutomationState, kind: AutomationKind, gap: Duration): AutomationStep {
        store.save(state)
        return AutomationStep.Acted(kind, gap)
    }

    private suspend fun readAfter(state: AutomationState, key: String?, now: Instant): AutomationStep? {
        val after = when (val read = api.quests()) {
            is ApiResult.Ok -> read.value
            is ApiResult.Err -> return stopFor(read)?.let { stop(state, it, now) }
        }
        val memory = state.quest ?: return null
        if (key == null) return null
        val quest = after.firstOrNull { keyOf(it) == key } ?: return null
        val moved = quest.progress > memory.lastProgress
        val updated = if (moved) memory.copy(lastProgress = quest.progress, stalled = 0) else memory.copy(stalled = memory.stalled + 1)
        val next = state.copy(quest = updated)
        store.save(next)
        val complete = quest.threshold > 0 && quest.progress >= quest.threshold
        if (!complete && updated.stalled >= QuestAutomationLimits.STALL_LIMIT) return stop(next, StopReason.NoProgress, now)
        return null
    }

    private fun keyOf(quest: UserQuest): String = quest.uuid.ifEmpty { quest.name + "|" + quest.createdAt }



    private sealed interface Found {
        data class One(val post: AutomationPost) : Found
        data object None : Found
        data class Failed(val error: ApiResult.Err) : Found
    }

    private suspend fun findPost(state: AutomationState, kind: AutomationKind): Found {
        val fits: (AutomationPost) -> Boolean = if (kind == AutomationKind.Piorun) {
            { !it.liked && !it.own && it.likesEnabled && !it.sensitive }
        } else {
            { !it.commented && !it.own && it.commentsEnabled && !it.sensitive }
        }
        for (feed in listOf(AutomationFeed.Hot, AutomationFeed.New)) {
            when (val read = api.posts(feed)) {
                is ApiResult.Ok -> read.value.firstOrNull { fits(it) && it.slug !in state.recentSlugs }?.let { return Found.One(it) }
                is ApiResult.Err -> return Found.Failed(read)
            }
        }
        return Found.None
    }



    private val hints = listOf("zbanow", "zablokow", "blokad", "zawiesz", "ograniczen", "captcha", "robot", "spam", "flood", "podejrzan")

    private val banWord = Regex("""\bban(ned|a|em|ie)?\b""")

    private fun hintOf(error: ApiResult.Err): String? {
        val text = (listOfNotNull(error.detail) + listOfNotNull((error.error as? ApiError.Validation)?.detail)).joinToString(" ").lowercase()
        return hints.firstOrNull { it in text } ?: banWord.find(text)?.value
    }

    private fun stopFor(error: ApiResult.Err): StopReason? = when (val e = error.error) {
        ApiError.Unauthorized -> StopReason.SignedOut
        is ApiError.LoginFailed -> when (e.kind) {
            is LoginError.Network -> null
            LoginError.BotProtection -> StopReason.Challenge
            is LoginError.RateLimited -> StopReason.TooManyRequests
            else -> StopReason.SignedOut
        }
        ApiError.Forbidden, ApiError.Locked -> StopReason.Forbidden
        is ApiError.RateLimited -> StopReason.TooManyRequests
        ApiError.Challenge -> StopReason.Challenge
        else -> if (hintOf(error) != null) StopReason.BanHint else null
    }

    private suspend fun failed(error: ApiResult.Err, state: AutomationState, now: Instant, slug: String? = null): AutomationStep {
        stopFor(error)?.let { return stop(state, it, now) }
        val settled = (slug?.let { state.remembering(it) } ?: state).copy(pending = null)
        return when (error.error) {
            is ApiError.Network, is ApiError.Server, is ApiError.LoginFailed -> {
                val failures = settled.transientFailures + 1
                store.save(settled.copy(transientFailures = failures))
                val wait = if (failures >= QuestAutomationLimits.TRANSIENT_LIMIT) QuestAutomationLimits.LONG_PAUSE else QuestAutomationLimits.TRANSIENT_WAIT
                AutomationStep.Waiting(WaitReason.Transient, wait)
            }
            else -> {
                val refusals = settled.refusals + 1
                if (refusals >= QuestAutomationLimits.REFUSAL_LIMIT) {
                    stop(settled.copy(refusals = refusals), StopReason.Refused, now)
                } else {
                    store.save(settled.copy(refusals = refusals))
                    if (state.pending != null) AutomationStep.Acted(state.pending.kind, (state.nextActionAt ?: now) - now) else idle(IdleReason.NoQuest, QuestAutomationLimits.IDLE_RECHECK)
                }
            }
        }
    }

    private suspend fun stop(state: AutomationState, reason: StopReason, now: Instant): AutomationStep.Stopped {
        val until = if (reason.locks) now + QuestAutomationLimits.STOP_DURATION else null
        store.save(state.copy(stoppedUntil = until, lastStop = StopRecord(reason, now), pending = null))
        return AutomationStep.Stopped(reason, until)
    }

    private fun idle(why: IdleReason, recheckIn: Duration) = AutomationStep.Idle(why, recheckIn)

    private fun nextGap(): Duration {
        val min = QuestAutomationLimits.MIN_GAP.inWholeMilliseconds
        val max = QuestAutomationLimits.MAX_GAP.inWholeMilliseconds
        val base = min + random.nextLong(max - min + 1)
        val jitter = random.nextLong(-JITTER_MILLIS, JITTER_MILLIS + 1)
        return (base + jitter).coerceIn(min, max).milliseconds
    }

    private companion object {
        const val JITTER_MILLIS = 5_000L
    }
}
