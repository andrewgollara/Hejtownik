package pl.hejtownik.android.moderation

import pl.hejtownik.core.model.ReportedType
import pl.hejtownik.core.moderation.BanDraft
import pl.hejtownik.core.moderation.BanDuration
import pl.hejtownik.core.moderation.ContentFlag
import pl.hejtownik.core.moderation.DecisionTarget
import pl.hejtownik.core.moderation.DecisionType
import pl.hejtownik.core.moderation.DeleteReason
import pl.hejtownik.core.moderation.ModerationAction
import pl.hejtownik.core.moderation.ReportDecisionDraft

data class DecisionForm(
    val type: DecisionType = DecisionType.Resolved,
    val actions: Set<ModerationAction> = emptySet(),
    val deleteReason: DeleteReason? = null,
    val textForAuthor: String = "",
    val tags: String = "",
    val flags: Set<ContentFlag> = emptySet(),
    val community: String = "",
    val moderatorNote: String = "",
    val warning: String = "",
    val banDuration: BanDuration = BanDuration.Days7,
    val banReason: String = "",
    val banNote: String = "",
    val comment: String = "",
    val applyToSameResource: Boolean = true,
) {
    override fun toString(): String = "DecisionForm(type=$type, actions=${actions.map { it.wire }})"

    fun toDraft(): ReportDecisionDraft {
        val kept = if (type == DecisionType.Rejected) actions.filter { it == ModerationAction.AccountObserved }.toSet() else actions
        return ReportDecisionDraft(
            type = type,
            actions = kept,
            comment = comment.ifBlank { null },
            deleteReason = deleteReason,
            textForAuthor = textForAuthor.ifBlank { null },
            tags = tags.split(',', ' ', '\n').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() },
            flags = flags.toList(),
            community = community.ifBlank { null },
            moderatorNote = moderatorNote.ifBlank { null },
            warning = warning.ifBlank { null },
            ban = if (ModerationAction.Ban in kept) BanDraft(banDuration, banReason, banNote.ifBlank { null }) else null,
            applyToSameResource = applyToSameResource,
        )
    }
}

fun decisionTargetOf(type: String?): DecisionTarget? = when (ReportedType.fromWire(type)) {
    ReportedType.Post -> DecisionTarget.Post
    ReportedType.Comment -> DecisionTarget.Comment
    ReportedType.User -> DecisionTarget.User
    else -> null
}
