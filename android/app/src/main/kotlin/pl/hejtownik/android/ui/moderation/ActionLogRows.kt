package pl.hejtownik.android.ui.moderation

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.commandcenter.ActionLogRowUi
import pl.hejtownik.core.moderation.ActionLogEntry
import pl.hejtownik.core.moderation.LoggedAction
import pl.hejtownik.core.moderation.LoggedTarget

internal fun ActionLogEntry.toRow() = ActionLogRowUi(at.toEpochMilliseconds(), action.labelRes(), target.labelRes(), targetHash)

@StringRes
internal fun LoggedAction.labelRes(): Int = when (this) {
    LoggedAction.Deleted -> R.string.action_log_action_deleted
    LoggedAction.TagsFixed -> R.string.action_log_action_tags_fixed
    LoggedAction.Flagged -> R.string.action_log_action_flagged
    LoggedAction.CommunityChanged -> R.string.action_log_action_community_changed
    LoggedAction.ModeratorNote -> R.string.action_log_action_moderator_note
    LoggedAction.Warning -> R.string.action_log_action_warning
    LoggedAction.Ban -> R.string.action_log_action_ban
    LoggedAction.ProfileCleared -> R.string.action_log_action_profile_cleared
    LoggedAction.AccountLocked -> R.string.action_log_action_account_locked
    LoggedAction.AccountObserved -> R.string.action_log_action_account_observed
    LoggedAction.Restored -> R.string.action_log_action_restored
    LoggedAction.Rejected -> R.string.action_log_action_rejected
}

@StringRes
internal fun LoggedTarget.labelRes(): Int = when (this) {
    LoggedTarget.Post -> R.string.action_log_target_post
    LoggedTarget.Comment -> R.string.action_log_target_comment
    LoggedTarget.User -> R.string.action_log_target_user
}
