package pl.hejtownik.android.ui

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.android.interact.ConversationAction
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.interact.OwnChange
import pl.hejtownik.android.interact.Relation
import pl.hejtownik.android.interact.RelationSubject
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.android.interact.WriteKind
import pl.hejtownik.android.standing.BanNotice
import pl.hejtownik.android.standing.formatDay
import java.time.ZoneId

fun interface StringSource {
    fun get(@StringRes id: Int, vararg args: Any): String
}

internal fun SnackbarText.render(strings: StringSource, ban: BanNotice? = null, zone: ZoneId = ZoneId.systemDefault(), viaProxy: Boolean = false): String = when (this) {


    is SnackbarText.WriteFailed -> if (what == WriteKind.Comment && reason == FailureReason.Network) {
        strings.get(R.string.snackbar_comment_unconfirmed)
    } else if (reason == FailureReason.Forbidden && ban != null) {

        ban.refusedWriteSentence(strings, zone)
    } else {
        val failed = strings.get(what.failedRes)


        val why = when {
            reason == FailureReason.Forbidden && what == WriteKind.FollowUser -> R.string.snackbar_reason_user_forbidden
            reason == FailureReason.Forbidden && viaProxy -> R.string.route_refused_reason
            else -> reason.reasonRes
        }
        if (why == null) failed else strings.get(R.string.snackbar_failed_with_reason, failed, strings.get(why))
    }
    is SnackbarText.FavoriteChanged ->
        strings.get(if (added) R.string.snackbar_favorite_added else R.string.snackbar_favorite_removed)
    is SnackbarText.FollowChanged ->
        strings.get(if (added) R.string.snackbar_follow_added else R.string.snackbar_follow_removed)
    is SnackbarText.CommentPosted -> strings.get(R.string.snackbar_comment_posted)
    SnackbarText.PostPublished -> strings.get(R.string.snackbar_post_published)
    is SnackbarText.OwnContentChanged -> strings.get(
        when (change) {
            OwnChange.PostEdited, OwnChange.CommentEdited -> R.string.snackbar_own_saved
            OwnChange.PostDeleted -> R.string.snackbar_own_post_deleted
            OwnChange.CommentDeleted -> R.string.snackbar_own_comment_deleted
        },
    )
    is SnackbarText.RelationChanged -> strings.get(relationRes(subject, relation, added), name)
    SnackbarText.NotificationsMarkedRead -> strings.get(R.string.snackbar_notifications_marked_read)
    is SnackbarText.NotificationMarkedRead -> strings.get(R.string.snackbar_notification_marked_read)
    is SnackbarText.ConversationArchived -> strings.get(R.string.snackbar_conversation_archived)
    is SnackbarText.PostHidden -> strings.get(R.string.snackbar_post_hidden)
    is SnackbarText.DraftDeleted -> strings.get(R.string.snackbar_draft_deleted)
    is SnackbarText.DraftSaved -> strings.get(if (withPictures) R.string.snackbar_draft_saved_no_pictures else R.string.snackbar_draft_saved)
    is SnackbarText.ConversationActionFailed -> strings.get(what.failedRes)
    SnackbarText.EliteLockRefused -> strings.get(R.string.snackbar_elite_lock_refused)
    SnackbarText.ModeratorRoleLost -> strings.get(R.string.snackbar_moderator_role_lost)
    is SnackbarText.WatchChangeFailed -> strings.get(if (notKept) R.string.snackbar_watch_change_not_kept else R.string.snackbar_watch_change_failed)
    SnackbarText.ActionNoLongerAvailable -> strings.get(R.string.snackbar_moderator_action_gone)
}

private val ConversationAction.failedRes: Int
    @StringRes get() = when (this) {
        ConversationAction.Archive -> R.string.snackbar_failed_conversation_archive
        ConversationAction.Unarchive -> R.string.snackbar_failed_conversation_unarchive
        ConversationAction.Delete -> R.string.snackbar_failed_conversation_delete
        ConversationAction.DeleteMessage -> R.string.snackbar_failed_message_delete
    }

@StringRes
private fun relationRes(subject: RelationSubject, relation: Relation, added: Boolean): Int = when (subject) {
    RelationSubject.User -> when (relation) {
        Relation.Follow -> if (added) R.string.snackbar_user_follow_added else R.string.snackbar_user_follow_removed
        Relation.Block -> if (added) R.string.snackbar_user_block_added else R.string.snackbar_user_block_removed
    }
    RelationSubject.Tag -> when (relation) {
        Relation.Follow -> if (added) R.string.snackbar_tag_follow_added else R.string.snackbar_tag_follow_removed
        Relation.Block -> if (added) R.string.snackbar_tag_block_added else R.string.snackbar_tag_block_removed
    }
}

private val WriteKind.failedRes: Int
    @StringRes get() = when (this) {
        WriteKind.Like -> R.string.snackbar_failed_like
        WriteKind.Unlike -> R.string.snackbar_failed_unlike
        WriteKind.CommentLike -> R.string.snackbar_failed_comment_like
        WriteKind.CommentUnlike -> R.string.snackbar_failed_comment_unlike
        WriteKind.Favorite -> R.string.snackbar_failed_favorite
        WriteKind.Unfavorite -> R.string.snackbar_failed_unfavorite
        WriteKind.Follow -> R.string.snackbar_failed_follow
        WriteKind.Unfollow -> R.string.snackbar_failed_unfollow
        WriteKind.Comment -> R.string.snackbar_failed_comment
        WriteKind.Post -> R.string.snackbar_failed_post
        WriteKind.FollowUser -> R.string.snackbar_failed_follow_user
        WriteKind.UnfollowUser -> R.string.snackbar_failed_unfollow_user
        WriteKind.BlockUser -> R.string.snackbar_failed_block_user
        WriteKind.UnblockUser -> R.string.snackbar_failed_unblock_user
        WriteKind.FollowTag -> R.string.snackbar_failed_follow_tag
        WriteKind.UnfollowTag -> R.string.snackbar_failed_unfollow_tag
        WriteKind.BlockTag -> R.string.snackbar_failed_block_tag
        WriteKind.UnblockTag -> R.string.snackbar_failed_unblock_tag
        WriteKind.MarkAllRead -> R.string.snackbar_failed_mark_read
        WriteKind.MarkRead -> R.string.snackbar_failed_mark_one_read
        WriteKind.JoinCommunity -> R.string.snackbar_failed_join_community
        WriteKind.LeaveCommunity -> R.string.snackbar_failed_leave_community
        WriteKind.PollVote -> R.string.snackbar_failed_poll_vote
        WriteKind.DeletePost -> R.string.snackbar_failed_delete_post
        WriteKind.DeleteComment -> R.string.snackbar_failed_delete_comment
        WriteKind.Setting -> R.string.snackbar_failed_setting
    }

internal fun BanNotice.refusedWriteSentence(strings: StringSource, zone: ZoneId): String =
    if (endsAt != null) strings.get(R.string.ban_refused_until, formatDay(endsAt, zone)) else strings.get(R.string.ban_refused)

private val FailureReason.reasonRes: Int?
    @StringRes get() = when (this) {
        FailureReason.Network -> R.string.snackbar_reason_network
        FailureReason.RateLimited -> R.string.snackbar_reason_rate_limited
        FailureReason.Server -> R.string.snackbar_reason_server
        FailureReason.Forbidden -> R.string.snackbar_reason_forbidden
        FailureReason.Other -> null
    }

internal val SnackbarActionLabel.labelRes: Int
    @StringRes get() = when (this) {
        SnackbarActionLabel.Retry -> R.string.snackbar_action_retry
        SnackbarActionLabel.Undo -> R.string.snackbar_action_undo
        SnackbarActionLabel.Show -> R.string.snackbar_action_show
    }
