package pl.hejtownik.core.moderation

import pl.hejtownik.core.model.ModeratorLevel

enum class DecisionTarget { Post, Comment, User }

enum class ModerationAction(val wire: String, val destructive: Boolean) {
    Deleted("deleted", destructive = true),
    TagsFixed("tags-fixed", destructive = false),
    Flagged("flagged", destructive = false),
    CommunityChanged("community-changed", destructive = false),
    ModeratorNote("moderator-note", destructive = false),
    Warning("warning", destructive = false),
    Ban("ban", destructive = true),
    ProfileCleared("profile-cleared", destructive = true),
    AccountLocked("account-locked", destructive = true),
    AccountObserved("account-observed", destructive = false),
}

fun allowedActions(target: DecisionTarget, level: ModeratorLevel): Set<ModerationAction> {
    if (!level.isModerator) return emptySet()
    val set = LinkedHashSet<ModerationAction>()
    when (target) {
        DecisionTarget.Post -> {
            set += listOf(
                ModerationAction.Deleted, ModerationAction.TagsFixed, ModerationAction.Flagged, ModerationAction.CommunityChanged,
                ModerationAction.ModeratorNote, ModerationAction.Ban, ModerationAction.AccountObserved,
            )
            if (level.hasAtLeast(ModeratorLevel.Admin)) set += ModerationAction.Warning
        }
        DecisionTarget.Comment -> {
            set += listOf(ModerationAction.Deleted, ModerationAction.Ban, ModerationAction.AccountObserved)
            if (level.hasAtLeast(ModeratorLevel.Admin)) set += ModerationAction.Warning
        }
        DecisionTarget.User -> {
            set += listOf(ModerationAction.Ban, ModerationAction.AccountObserved)
            if (level.hasAtLeast(ModeratorLevel.Moderator)) set += listOf(ModerationAction.ProfileCleared, ModerationAction.AccountLocked)
        }
    }
    return set
}

enum class DecisionType { Resolved, Rejected }

enum class DeleteReason(val wire: String, val text: String) {
    Harassment("harassment", "Nękanie i agresja"),
    Spam("spam", "Spam"),
    Flood("flood", "Flood"),
    WrongTags("wrong-tags", "Błędne tagi"),
    Nudity("nudity", "Nagość"),
    Disinformation("disinformation", "Dezinformacja"),
    Privacy("privacy", "Naruszenie prywatności"),
    Illegal("illegal", "Treści niezgodne z prawem"),
    Duplicate("duplicate", "Duplikat"),
    Copyright("copyright", "Naruszenie praw autorskich"),
    AuthorRequest("author-request", "Na prośbę autora"),
}

enum class ContentFlag(val wire: String) {
    Nsfw("nsfw"),
    Controversial("controversial"),
    WarContent("war_content"),
}

enum class BanDuration(val wire: String) {
    Hour1("1h"),
    Hours12("12h"),
    Hours24("24h"),
    Days7("7d"),
    Days30("30d"),
}

data class BanDraft(val duration: BanDuration, val reason: String, val note: String? = null) {

    override fun toString(): String = "BanDraft(duration=$duration)"
}

data class ReportDecisionDraft(
    val type: DecisionType,
    val actions: Set<ModerationAction> = emptySet(),
    val comment: String? = null,
    val deleteReason: DeleteReason? = null,
    val textForAuthor: String? = null,
    val tags: List<String> = emptyList(),
    val flags: List<ContentFlag> = emptyList(),
    val community: String? = null,
    val moderatorNote: String? = null,
    val warning: String? = null,
    val ban: BanDraft? = null,
    val applyToSameResource: Boolean = true,
) {
    override fun toString(): String = "ReportDecisionDraft(type=$type, actions=${actions.map { it.wire }})"
}

sealed interface DecisionProblem {
    data class NotAllowed(val action: ModerationAction) : DecisionProblem
    data object ResolvedNeedsAnAction : DecisionProblem
    data object RejectionMayOnlyObserve : DecisionProblem
    data object DeleteNeedsReason : DecisionProblem
    data object DeleteExcludesPostEdits : DecisionProblem
    data object TagCount : DecisionProblem
    data object TagInvalid : DecisionProblem
    data object FlagsMissing : DecisionProblem
    data object CommunityMissing : DecisionProblem
    data object WarningLength : DecisionProblem
    data object BanMissing : DecisionProblem
    data object BanReasonLength : DecisionProblem
    data object BanNoteLength : DecisionProblem
    data object NoteLength : DecisionProblem
}

const val WARNING_MIN = 3
const val WARNING_MAX = 1000
const val BAN_REASON_MIN = 3
const val BAN_REASON_MAX = 255
const val BAN_NOTE_MAX = 2000
const val MODERATOR_NOTE_MAX = 2000
const val TAGS_MIN = 1
const val TAGS_MAX = 10
const val TAG_MIN_LENGTH = 2
const val TAG_MAX_LENGTH = 30

private fun isTag(tag: String): Boolean =
    tag.length in TAG_MIN_LENGTH..TAG_MAX_LENGTH && tag.all { it.isLetterOrDigit() || it == '_' }

fun validateDecision(draft: ReportDecisionDraft, target: DecisionTarget, level: ModeratorLevel): List<DecisionProblem> {
    val problems = ArrayList<DecisionProblem>()
    val allowed = allowedActions(target, level)
    draft.actions.filter { it !in allowed }.forEach { problems += DecisionProblem.NotAllowed(it) }
    if (draft.type == DecisionType.Rejected) {
        if (draft.actions.any { it != ModerationAction.AccountObserved }) problems += DecisionProblem.RejectionMayOnlyObserve
        return problems
    }
    if (draft.actions.isEmpty()) problems += DecisionProblem.ResolvedNeedsAnAction
    if (ModerationAction.Deleted in draft.actions) {
        if (draft.deleteReason == null) problems += DecisionProblem.DeleteNeedsReason
        if (draft.actions.any { it == ModerationAction.TagsFixed || it == ModerationAction.Flagged || it == ModerationAction.CommunityChanged }) {
            problems += DecisionProblem.DeleteExcludesPostEdits
        }
    }
    if (ModerationAction.TagsFixed in draft.actions) {
        if (draft.tags.size !in TAGS_MIN..TAGS_MAX) problems += DecisionProblem.TagCount
        if (draft.tags.any { !isTag(it) }) problems += DecisionProblem.TagInvalid
    }
    if (ModerationAction.Flagged in draft.actions && draft.flags.isEmpty()) problems += DecisionProblem.FlagsMissing
    if (ModerationAction.CommunityChanged in draft.actions && draft.community?.trim().isNullOrEmpty()) problems += DecisionProblem.CommunityMissing
    if (ModerationAction.Warning in draft.actions && draft.warning?.trim()?.length !in WARNING_MIN..WARNING_MAX) problems += DecisionProblem.WarningLength
    if (ModerationAction.Ban in draft.actions) {
        val ban = draft.ban
        if (ban == null) {
            problems += DecisionProblem.BanMissing
        } else {
            if (ban.reason.trim().length !in BAN_REASON_MIN..BAN_REASON_MAX) problems += DecisionProblem.BanReasonLength
            if ((ban.note?.trim()?.length ?: 0) > BAN_NOTE_MAX) problems += DecisionProblem.BanNoteLength
        }
    }
    if (ModerationAction.ModeratorNote in draft.actions && (draft.moderatorNote?.trim()?.length ?: 0) !in 1..MODERATOR_NOTE_MAX) problems += DecisionProblem.NoteLength
    return problems
}

sealed interface Effect {

    val irreversible: Boolean

    data class DeletesContent(val target: DecisionTarget, val reason: DeleteReason?, override val irreversible: Boolean) : Effect
    data class BansUser(val username: String, val duration: BanDuration) : Effect {
        override val irreversible: Boolean get() = true
    }
    data class ClearsProfile(val username: String) : Effect {
        override val irreversible: Boolean get() = true
    }
    data class LocksAccount(val username: String) : Effect {
        override val irreversible: Boolean get() = true
    }
    data class WarnsUser(val username: String) : Effect {
        override val irreversible: Boolean get() = false
    }
    data class ObservesAccount(val username: String) : Effect {
        override val irreversible: Boolean get() = false
    }
    data class ChangesPost(val what: ModerationAction) : Effect {
        override val irreversible: Boolean get() = false
    }
    data class RestoresPost(val slug: String) : Effect {
        override val irreversible: Boolean get() = false
    }
    data class ResolvesReports(val count: Int, val resolved: Boolean) : Effect {
        override val irreversible: Boolean get() = false
    }
}

class ReportDecision private constructor(val draft: ReportDecisionDraft, val target: DecisionTarget) {
    override fun toString(): String = "ReportDecision($draft)"

    companion object {

        fun createOrNull(draft: ReportDecisionDraft, target: DecisionTarget, level: ModeratorLevel): ReportDecision? =
            if (validateDecision(draft, target, level).isEmpty()) ReportDecision(draft, target) else null
    }

    fun effects(username: String, reportCount: Int): List<Effect> {
        val list = ArrayList<Effect>()
        for (action in draft.actions) {
            when (action) {
                ModerationAction.Deleted -> list += Effect.DeletesContent(target, draft.deleteReason, irreversible = target == DecisionTarget.Comment)
                ModerationAction.Ban -> draft.ban?.let { list += Effect.BansUser(username, it.duration) }
                ModerationAction.ProfileCleared -> list += Effect.ClearsProfile(username)
                ModerationAction.AccountLocked -> list += Effect.LocksAccount(username)
                ModerationAction.Warning -> list += Effect.WarnsUser(username)
                ModerationAction.AccountObserved -> list += Effect.ObservesAccount(username)
                ModerationAction.TagsFixed, ModerationAction.Flagged, ModerationAction.CommunityChanged, ModerationAction.ModeratorNote ->
                    list += Effect.ChangesPost(action)
            }
        }
        val count = if (draft.applyToSameResource) reportCount else 1
        list += Effect.ResolvesReports(count, resolved = draft.type == DecisionType.Resolved)
        return list
    }

    val needsConfirmation: Boolean get() = draft.actions.any { it.destructive }
}
