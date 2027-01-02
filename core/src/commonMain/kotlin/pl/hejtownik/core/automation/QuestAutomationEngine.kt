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
    private val utcOffset: (Instant) -> Duration,
) {
    private val mutex = Mutex()
    private var cache: Candidates? = null
    private var currentTask: QuestTask? = null
    private var actedNote: AutomationNote? = null

    private var routeBlockedSince: Instant? = null

    private val blockedSkips = HashSet<String>()

    private class Candidates(val account: String?, val at: Instant, val posts: List<AutomationPost>)

    suspend fun step(): AutomationStep {
        if (!mutex.tryLock()) return AutomationStep.Busy
        try {
            currentTask = null
            actedNote = null
            val result = stepLocked()
            noteFor(result)?.let { saveNote(it) }
            return result
        } finally {
            mutex.unlock()
        }
    }

    private fun noteFor(step: AutomationStep): AutomationNote? = when (step) {
        is AutomationStep.Acted -> actedNote
        is AutomationStep.Idle -> AutomationNote(noteOf(step.why), currentTask)
        is AutomationStep.Waiting -> when (step.why) {
            WaitReason.Gap, WaitReason.Budget -> null
            WaitReason.HourlyCap -> AutomationNote(NoteCode.HourlyCap, currentTask, clock.now() + step.retryIn)
            WaitReason.DailyCap -> AutomationNote(NoteCode.DailyCap, currentTask, clock.now() + step.retryIn)
            WaitReason.QuietHours -> AutomationNote(NoteCode.QuietHours, currentTask, clock.now() + step.retryIn)
            WaitReason.ReadCap -> AutomationNote(NoteCode.ReadCap, currentTask, clock.now() + step.retryIn)
            WaitReason.RouteBlocked -> AutomationNote(NoteCode.RouteBlocked)
            WaitReason.Transient -> AutomationNote(NoteCode.Transient, currentTask)
        }
        else -> null
    }

    private fun noteOf(why: IdleReason): NoteCode = when (why) {
        IdleReason.NoQuest -> NoteCode.NoQuest
        IdleReason.QuestComplete -> NoteCode.QuestComplete
        IdleReason.NoThreshold -> NoteCode.NoThreshold
        IdleReason.NotAutomated -> NoteCode.NotAutomated
        IdleReason.NeedsOthers -> NoteCode.NeedsOthers
        IdleReason.DryRunDone -> NoteCode.DryRunDone
        IdleReason.BlocksUnknown -> NoteCode.BlocksUnknown
        IdleReason.KindOff -> NoteCode.KindOff
        IdleReason.NoCandidates -> NoteCode.NoCandidates
        IdleReason.NoCommentText -> NoteCode.NoCommentText
        IdleReason.StartPending -> NoteCode.StartPending
    }

    private suspend fun saveNote(note: AutomationNote) {
        val user = account() ?: return
        val saved = loadFor(user)
        if (saved.note != note) store.save(saved.copy(note = note))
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
        val quiet = cfg.quietHours.remaining(msOfLocalDay(now))
        if (quiet > Duration.ZERO) return AutomationStep.Waiting(WaitReason.QuietHours, quiet)
        try {
            route.check()
        } catch (_: RouteBlockedException) {
            val since = routeBlockedSince ?: now
            routeBlockedSince = since
            if (now - since >= QuestAutomationLimits.ROUTE_STOP_AFTER) {
                routeBlockedSince = null
                return stop(state, StopReason.RouteClosed, now)
            }
            return AutomationStep.Waiting(WaitReason.RouteBlocked, QuestAutomationLimits.ROUTE_RECHECK)
        }
        routeBlockedSince = null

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

    private fun msOfLocalDay(now: Instant): Long {
        val local = now.toEpochMilliseconds() + utcOffset(now).inWholeMilliseconds
        return ((local % DAY_MILLIS) + DAY_MILLIS) % DAY_MILLIS
    }

    private fun resolvePending(state: AutomationState, pending: PendingAction): AutomationState = when (pending.kind) {
        AutomationKind.Start -> state.copy(pending = null, startRetryAt = pending.at + QuestAutomationLimits.START_RETRY)
        AutomationKind.CommentLike -> {
            val uuid = pending.commentUuid
            (if (uuid != null) state.rememberingComment(CommentLikeRecord(uuid, pending.target.orEmpty(), pending.author.orEmpty(), pending.at)) else state).copy(pending = null)
        }
        else -> (pending.target?.let { state.remembering(it) } ?: state).copy(pending = null)
    }



    private suspend fun nothingRunning(cfg: AutomationSettings, state: AutomationState, quests: List<UserQuest>, now: Instant): AutomationStep {

        val why = if (QuestPlan.newest(quests)?.status == QuestStatus.Completed) IdleReason.QuestComplete else IdleReason.NoQuest
        if (!cfg.start || cfg.dryRun) return idle(why, QuestAutomationLimits.IDLE_RECHECK)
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
                actedNote = AutomationNote(NoteCode.Working)
                AutomationStep.Acted(AutomationKind.Start, gap)
            }
            is ApiResult.Err -> when (result.error) {

                ApiError.Conflict -> if (hintOf(result) == null) acted(begun.copy(pending = null), AutomationKind.Start, gap) else failed(result, begun, now)
                else -> failed(result, begun, now)
            }
        }
    }



    private suspend fun runningQuest(cfg: AutomationSettings, state0: AutomationState, quest: UserQuest, now: Instant): AutomationStep {
        var state = state0
        val wording = QuestWordings.read(quest)
        val task = wording.task
        currentTask = task
        val kind = when (task) {
            QuestTask.GivePioruny -> if (cfg.piorun) AutomationKind.Piorun else return idle(IdleReason.KindOff, QuestAutomationLimits.IDLE_RECHECK)
            QuestTask.GivePiorunyToComments -> if (cfg.piorun) AutomationKind.CommentLike else return idle(IdleReason.KindOff, QuestAutomationLimits.IDLE_RECHECK)
            QuestTask.WriteComments -> if (cfg.comment) AutomationKind.Comment else return idle(IdleReason.KindOff, QuestAutomationLimits.IDLE_RECHECK)
            QuestTask.Other -> {
                val why = if (wording.axis == QuestAxis.Earn) IdleReason.NeedsOthers else IdleReason.NotAutomated
                return idle(why, QuestAutomationLimits.IDLE_RECHECK)
            }
        }
        if (quest.threshold <= 0) return idle(IdleReason.NoThreshold, QuestAutomationLimits.IDLE_RECHECK)
        if (quest.progress >= quest.threshold) return idle(IdleReason.QuestComplete, QuestAutomationLimits.IDLE_RECHECK)

        if (kind == AutomationKind.CommentLike && !api.blocksKnown()) return idle(IdleReason.BlocksUnknown, QuestAutomationLimits.NO_CANDIDATES_RECHECK)

        val key = keyOf(quest)
        var memory = state.quest?.takeIf { it.key == key } ?: QuestMemory(key = key, baseline = quest.progress, lastProgress = quest.progress)

        if (!cfg.dryRun && !memory.proved && memory.probes > 0) {
            if (quest.progress > memory.baseline) {
                memory = memory.copy(proved = true, lastProgress = quest.progress, stalled = 0)
            } else if (memory.probes >= QuestAutomationLimits.PROBE_ACTIONS) {
                return stop(state.copy(quest = memory), StopReason.NoProgress, now)
            }
        }
        if (memory.given >= quest.threshold - memory.baseline) return idle(IdleReason.QuestComplete, QuestAutomationLimits.IDLE_RECHECK)
        val rehearsed = state.dryLog.filter { it.questKey == key }
        if (cfg.dryRun && rehearsed.size >= QuestAutomationLimits.DRY_RUN_LIMIT) return idle(IdleReason.DryRunDone, QuestAutomationLimits.IDLE_RECHECK)

        val text: String?
        if (kind == AutomationKind.Comment) {
            text = AutomationComments.pick(cfg.comments, state.lastComment, random) ?: return idle(IdleReason.NoCommentText, QuestAutomationLimits.IDLE_RECHECK)
        } else {
            text = null
        }

        val rehearsedLikes = if (cfg.dryRun) rehearsed.mapNotNull { e -> e.commentUuid?.let { CommentLikeRecord(it, e.postSlug, e.author.orEmpty(), e.at) } } else emptyList()
        val skip = (if (cfg.dryRun) rehearsed.mapNotNullTo(HashSet()) { it.commentUuid ?: it.postSlug } else HashSet()) + blockedSkips
        val (picked, readState) = findCandidate(state, kind, now, skip, rehearsedLikes)
        state = readState
        val post: AutomationPost
        val comment: AutomationComment?
        when (picked) {
            is Pick.OnePost -> { post = picked.post; comment = null }
            is Pick.OneComment -> { post = picked.choice.post; comment = picked.choice.comment }
            Pick.None -> return idle(IdleReason.NoCandidates, QuestAutomationLimits.NO_CANDIDATES_RECHECK)
            is Pick.Capped -> return AutomationStep.Waiting(WaitReason.ReadCap, picked.wait)
            is Pick.Failed -> return failed(picked.error, state, now)
        }

        val gap = nextGap()
        if (cfg.dryRun) {
            val entry = DryRunEntry(now, kind, post.slug, comment?.uuid, comment?.author, comment?.snippet.orEmpty(), key)
            actedNote = AutomationNote(NoteCode.DryRun, task)
            return acted(state.rehearsing(entry).copy(nextActionAt = now + gap, quest = memory), kind, gap)
        }
        val begun = state.copy(
            actions = state.actions + now,
            nextActionAt = now + gap,
            pending = PendingAction(
                kind,
                post.slug.stored(StoredFields.SLUG),
                now,
                commentUuid = comment?.uuid?.stored(StoredFields.UUID),
                author = comment?.author?.stored(StoredFields.AUTHOR),
            ),
            quest = memory,
            lastComment = text ?: state.lastComment,
            dryLog = emptyList(),
        )
        store.save(begun)

        val live = settings()
        if (!live.enabled) {
            store.save(begun.copy(pending = null, actions = state.actions, dryLog = state.dryLog))
            return AutomationStep.Off
        }

        if (live.dryRun) {
            store.save(begun.copy(pending = null, actions = state.actions, nextActionAt = state.nextActionAt, dryLog = state.dryLog))
            return AutomationStep.Inactive
        }

        if (comment != null) {
            val refused = when {
                !api.blocksKnown() -> IdleReason.BlocksUnknown
                api.isBlocked(comment.author) -> IdleReason.NoCandidates.also { blockedSkips += comment.uuid }
                else -> null
            }
            if (refused != null) {
                store.save(begun.copy(pending = null, actions = state.actions, nextActionAt = state.nextActionAt))
                return idle(refused, QuestAutomationLimits.MIN_GAP)
            }
        }
        val result = when (kind) {
            AutomationKind.Piorun -> api.like(post.slug)
            AutomationKind.CommentLike -> api.likeComment(post.slug, checkNotNull(comment).uuid)
            else -> api.comment(post.slug, checkNotNull(text))
        }
        val remember: (AutomationState) -> AutomationState = { st ->
            if (comment != null) st.rememberingComment(CommentLikeRecord(comment.uuid, post.slug, comment.author, now)) else st.remembering(post.slug)
        }

        val spaced = begun.copy(nextActionAt = clock.now() + gap)
        actedNote = AutomationNote(if (memory.proved) NoteCode.Working else NoteCode.Probing, task)
        return when (result) {
            is ApiResult.Ok -> {
                val done = remember(spaced).copy(
                    pending = null,
                    transientFailures = 0,
                    refusals = 0,
                    quest = memory.copy(given = memory.given + 1, probes = if (memory.proved) memory.probes else memory.probes + 1, skips = 0),
                )
                store.save(done)
                readAfter(done, key, now) ?: AutomationStep.Acted(kind, gap)
            }
            is ApiResult.Err -> when (result.error) {

                ApiError.NotFound -> skipped(remember(spaced), memory, kind, gap, now)
                ApiError.Conflict -> if (hintOf(result) == null) skipped(remember(spaced), memory, kind, gap, now) else failed(result, begun, now, remember)
                else -> failed(result, begun, now, remember)
            }
        }
    }

    private suspend fun skipped(state: AutomationState, memory: QuestMemory, kind: AutomationKind, gap: Duration, now: Instant): AutomationStep {
        val streak = memory.skips + 1
        val settled = state.copy(pending = null, quest = memory.copy(skips = streak))
        if (streak >= QuestAutomationLimits.GONE_STREAK_LIMIT) return stop(settled, StopReason.Refused, now)
        return acted(settled, kind, gap)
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
        if (key == null || !memory.proved) return null
        val quest = after.firstOrNull { keyOf(it) == key } ?: return null
        val moved = quest.progress > memory.lastProgress
        val updated = if (moved) memory.copy(lastProgress = quest.progress, stalled = 0) else memory.copy(stalled = memory.stalled + 1)
        val next = state.copy(quest = updated)
        store.save(next)
        val complete = quest.threshold > 0 && quest.progress >= quest.threshold
        if (!complete && updated.stalled >= QuestAutomationLimits.STALL_LIMIT) return stop(next, StopReason.NoProgress, now)
        return null
    }

    private fun keyOf(quest: UserQuest): String {
        val raw = quest.uuid.ifEmpty { quest.name + "|" + quest.createdAt }
        if (raw.length <= StoredFields.UUID) return raw
        return raw.take(KEY_HEAD).let { if (it.last().isHighSurrogate()) it.dropLast(1) else it } + "#" + raw.hashCode().toUInt().toString(16)
    }



    private sealed interface Pick {
        data class OnePost(val post: AutomationPost) : Pick
        data class OneComment(val choice: CommentChoice) : Pick
        data object None : Pick
        data class Failed(val error: ApiResult.Err) : Pick
        data class Capped(val wait: Duration) : Pick
    }

    private fun pickFrom(posts: List<AutomationPost>, state: AutomationState, kind: AutomationKind, now: Instant, skip: Set<String>, rehearsedLikes: List<CommentLikeRecord>): Pick? = when (kind) {
        AutomationKind.CommentLike -> CommentChooser.choose(posts, state.commentLikes + rehearsedLikes, now, skip)?.let { Pick.OneComment(it) }
        AutomationKind.Piorun -> posts.firstOrNull { !it.liked && !it.own && it.likesEnabled && !it.sensitive && it.slug.stored(StoredFields.SLUG) !in state.recentSlugs && it.slug !in skip }?.let { Pick.OnePost(it) }
        else -> posts.firstOrNull { !it.commented && !it.own && it.commentsEnabled && !it.sensitive && it.slug.stored(StoredFields.SLUG) !in state.recentSlugs }?.let { Pick.OnePost(it) }
    }

    private suspend fun findCandidate(state: AutomationState, kind: AutomationKind, now: Instant, skip: Set<String>, rehearsedLikes: List<CommentLikeRecord>): Pair<Pick, AutomationState> {
        cache?.takeIf { it.account == state.account && now - it.at < QuestAutomationLimits.QUEUE_TTL }?.let { fresh ->
            pickFrom(fresh.posts, state, kind, now, skip, rehearsedLikes)?.let { return it to state }
        }
        var current = state
        blockedSkips.clear()
        val collected = mutableListOf<AutomationPost>()
        for (feed in listOf(AutomationFeed.Hot, AutomationFeed.New)) {
            val wait = current.waitForRoom(current.reads, now, 1.hours, QuestAutomationLimits.MAX_READS_PER_HOUR)
            if (wait > Duration.ZERO) return Pick.Capped(wait) to current
            current = current.copy(reads = current.reads + now)
            store.save(current)
            when (val read = api.posts(feed)) {
                is ApiResult.Ok -> {
                    collected += read.value
                    pickFrom(collected, current, kind, now, skip, rehearsedLikes)?.let {
                        cache = Candidates(current.account, now, collected.toList())
                        return it to current
                    }
                }
                is ApiResult.Err -> return Pick.Failed(read) to current
            }
        }
        cache = Candidates(current.account, now, collected.toList())
        return Pick.None to current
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

    private suspend fun failed(error: ApiResult.Err, state: AutomationState, now: Instant, remember: ((AutomationState) -> AutomationState)? = null): AutomationStep {
        stopFor(error)?.let { return stop(state, it, now) }
        val settled = (remember?.invoke(state) ?: state).copy(pending = null)
        return when (error.error) {
            is ApiError.Network, is ApiError.Server, is ApiError.LoginFailed -> {
                val failures = settled.transientFailures + 1
                if (failures >= QuestAutomationLimits.TRANSIENT_STOP_LIMIT && error.error is ApiError.Server) {
                    return stop(settled.copy(transientFailures = failures), StopReason.ServerErrors, now)
                }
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
        const val DAY_MILLIS = 86_400_000L
        const val KEY_HEAD = 40
    }
}
