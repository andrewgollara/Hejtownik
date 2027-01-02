package pl.hejtownik.core.moderation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.ModeratorLevel

enum class ContentAction(val minLevel: ModeratorLevel) {
    Delete(ModeratorLevel.Moderator1),
    RestorePost(ModeratorLevel.Moderator),
    SetNsfw(ModeratorLevel.Moderator1),
    ChangeCommunity(ModeratorLevel.Moderator1),
    ModeratorNote(ModeratorLevel.Moderator1),
    WarnAuthor(ModeratorLevel.Moderator),
}

fun allowedContentActions(target: DecisionTarget, level: ModeratorLevel, isDeleted: Boolean): Set<ContentAction> {
    if (!level.isModerator) return emptySet()
    val candidates = when (target) {
        DecisionTarget.Post -> if (isDeleted) listOf(ContentAction.RestorePost) else listOf(
            ContentAction.Delete, ContentAction.SetNsfw, ContentAction.ChangeCommunity, ContentAction.ModeratorNote, ContentAction.WarnAuthor,
        )
        DecisionTarget.Comment -> if (isDeleted) emptyList() else listOf(ContentAction.Delete, ContentAction.WarnAuthor)
        DecisionTarget.User -> emptyList()
    }
    return candidates.filter { level.hasAtLeast(it.minLevel) }.toSet()
}

interface ModerationWrites {
    val available: Boolean

    suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit>
    suspend fun deleteContent(target: DecisionTarget, identifier: String, postSlug: String?, reason: DeleteReason, textForAuthor: String?): ApiResult<Unit>
    suspend fun restorePost(slug: String): ApiResult<Unit>
    suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?): ApiResult<Unit>
    suspend fun warnUser(username: String, reason: String): ApiResult<Unit>
}

object UnavailableModerationWrites : ModerationWrites {
    override val available: Boolean get() = false
    private val unavailable = ApiResult.Err(ApiError.Validation("moderator writes are not available"))

    override suspend fun decide(reportUuid: String, decision: ReportDecision): ApiResult<Unit> = unavailable
    override suspend fun deleteContent(target: DecisionTarget, identifier: String, postSlug: String?, reason: DeleteReason, textForAuthor: String?): ApiResult<Unit> = unavailable
    override suspend fun restorePost(slug: String): ApiResult<Unit> = unavailable
    override suspend fun setPostFlags(slug: String, nsfw: Boolean?, community: String?, moderatorNote: String?): ApiResult<Unit> = unavailable
    override suspend fun warnUser(username: String, reason: String): ApiResult<Unit> = unavailable
}

sealed interface ModerationOp {
    val effects: List<Effect>

    val minLevel: ModeratorLevel

    val needsSecondTap: Boolean get() = effects.any { it.irreversible || it is Effect.DeletesContent }

    data class Decide(val reportUuid: String, val decision: ReportDecision, override val effects: List<Effect>) : ModerationOp {
        override val minLevel: ModeratorLevel
            get() = listOf(ModeratorLevel.Moderator1, ModeratorLevel.Moderator, ModeratorLevel.Admin)
                .firstOrNull { level -> decision.draft.actions.all { it in allowedActions(decision.target, level) } } ?: ModeratorLevel.Admin
        override val needsSecondTap: Boolean get() = decision.needsConfirmation
        override fun toString(): String = "Decide($decision)"
    }

    data class Delete(
        val target: DecisionTarget,
        val identifier: String,
        val postSlug: String?,
        val username: String,
        val reason: DeleteReason,
        val textForAuthor: String?,
    ) : ModerationOp {
        override val minLevel: ModeratorLevel get() = ModeratorLevel.Moderator1
        override val effects: List<Effect> get() = listOf(Effect.DeletesContent(target, reason, irreversible = target == DecisionTarget.Comment))
        override fun toString(): String = "Delete($target, $reason)"
    }

    data class Restore(val slug: String) : ModerationOp {
        override val minLevel: ModeratorLevel get() = ModeratorLevel.Moderator
        override val effects: List<Effect> get() = listOf(Effect.RestoresPost(slug))
    }

    data class Flags(val slug: String, val nsfw: Boolean?, val community: String?, val moderatorNote: String?) : ModerationOp {
        override val minLevel: ModeratorLevel get() = ModeratorLevel.Moderator1
        override val effects: List<Effect>
            get() = buildList {
                if (nsfw != null) add(Effect.ChangesPost(ModerationAction.Flagged))
                if (community != null) add(Effect.ChangesPost(ModerationAction.CommunityChanged))
                if (moderatorNote != null) add(Effect.ChangesPost(ModerationAction.ModeratorNote))
            }
        override fun toString(): String = "Flags($slug)"
    }

    data class Warn(val username: String, val reason: String) : ModerationOp {
        override val minLevel: ModeratorLevel get() = ModeratorLevel.Moderator
        override val effects: List<Effect> get() = listOf(Effect.WarnsUser(username))
        override fun toString(): String = "Warn($username)"
    }
}

sealed interface ModerationFlowState {
    data object Idle : ModerationFlowState

    data class Confirming(val op: ModerationOp, val armed: Boolean) : ModerationFlowState
    data class Submitting(val op: ModerationOp) : ModerationFlowState
    data object Done : ModerationFlowState
    data class Failed(val outcome: FailureOutcome) : ModerationFlowState
}

enum class FailureOutcome {
    Unavailable,

    NotAllowed,

    Forbidden,

    Locked,

    NotFound,

    Rejected,

    Other,
}

class ModerationFlow(
    private val scope: CoroutineScope,
    private val writes: ModerationWrites,
    private val level: () -> ModeratorLevel,
    private val enabled: Boolean,
    private val log: ActionLogSink = ActionLogSink.None,
) {
    private val _state = MutableStateFlow<ModerationFlowState>(ModerationFlowState.Idle)
    val state: StateFlow<ModerationFlowState> = _state.asStateFlow()
    private var job: Job? = null

    fun request(op: ModerationOp) {

        if (_state.value != ModerationFlowState.Idle) return
        _state.value = when {
            !enabled || !writes.available -> ModerationFlowState.Failed(FailureOutcome.Unavailable)
            !level().hasAtLeast(op.minLevel) -> ModerationFlowState.Failed(FailureOutcome.NotAllowed)
            else -> ModerationFlowState.Confirming(op, armed = !op.needsSecondTap)
        }
    }

    fun confirm() {
        val current = _state.value as? ModerationFlowState.Confirming ?: return
        if (!current.armed) {
            _state.value = current.copy(armed = true)
            return
        }

        if (!enabled || !writes.available || !level().hasAtLeast(current.op.minLevel)) {
            _state.value = ModerationFlowState.Failed(FailureOutcome.NotAllowed)
            return
        }
        _state.value = ModerationFlowState.Submitting(current.op)
        val epoch = log.epoch()
        job = scope.launch {
            val result = submit(current.op)
            _state.value = when (result) {
                is ApiResult.Ok -> ModerationFlowState.Done
                is ApiResult.Err -> ModerationFlowState.Failed(outcomeOf(result.error))
            }
            if (result is ApiResult.Ok) recordDone(current.op, epoch)
        }
    }

    fun cancel() {
        if (_state.value is ModerationFlowState.Confirming) _state.value = ModerationFlowState.Idle
    }

    fun acknowledge() {
        val current = _state.value
        if (current is ModerationFlowState.Done || current is ModerationFlowState.Failed) _state.value = ModerationFlowState.Idle
    }

    private suspend fun recordDone(op: ModerationOp, epoch: Long) {
        withContext(NonCancellable) {
            try {
                log.done(op, epoch)
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun submit(op: ModerationOp): ApiResult<Unit> = when (op) {
        is ModerationOp.Decide -> writes.decide(op.reportUuid, op.decision)
        is ModerationOp.Delete -> writes.deleteContent(op.target, op.identifier, op.postSlug, op.reason, op.textForAuthor)
        is ModerationOp.Restore -> writes.restorePost(op.slug)
        is ModerationOp.Flags -> writes.setPostFlags(op.slug, op.nsfw, op.community, op.moderatorNote)
        is ModerationOp.Warn -> writes.warnUser(op.username, op.reason)
    }

    private fun outcomeOf(error: ApiError): FailureOutcome = when (error) {
        ApiError.Forbidden, ApiError.Unauthorized -> FailureOutcome.Forbidden
        ApiError.Locked -> FailureOutcome.Locked
        ApiError.NotFound -> FailureOutcome.NotFound
        is ApiError.Validation -> FailureOutcome.Rejected
        else -> FailureOutcome.Other
    }
}
