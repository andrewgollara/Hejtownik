package pl.hejtownik.android.interact

import java.util.concurrent.atomic.AtomicBoolean

sealed interface SnackbarText {
    val key: String

    data class WriteFailed(val what: WriteKind, val reason: FailureReason, val target: String) : SnackbarText {
        override val key: String get() = "failed:${what.name}:$target"
    }

    data class FavoriteChanged(val added: Boolean, val slug: String) : SnackbarText {
        override val key: String get() = "favorite:$added:$slug"
    }

    data class FollowChanged(val added: Boolean, val slug: String) : SnackbarText {
        override val key: String get() = "follow:$added:$slug"
    }

    data class CommentPosted(val slug: String) : SnackbarText {
        override val key: String get() = "comment-posted:$slug"
    }

    data class OwnContentChanged(val change: OwnChange, val slug: String) : SnackbarText {
        override val key: String get() = "own:${change.name}:$slug"
    }

    data object PostPublished : SnackbarText {
        override val key: String get() = "post-published"
    }

    data class RelationChanged(val subject: RelationSubject, val relation: Relation, val added: Boolean, val name: String) : SnackbarText {
        override val key: String get() = "relation:${subject.name}:${relation.name}:$added:$name"
    }

    data class NotificationMarkedRead(val id: String) : SnackbarText {
        override val key: String get() = "notification-read:$id"
    }

    data object NotificationsMarkedRead : SnackbarText {
        override val key: String get() = "notifications-marked-read"
    }

    data class PostHidden(val slug: String) : SnackbarText {
        override val key: String get() = "post-hidden:$slug"
    }

    data class ConversationArchived(val uuid: String) : SnackbarText {
        override val key: String get() = "conversation-archived:$uuid"
    }

    data class DraftDeleted(val id: String) : SnackbarText {
        override val key: String get() = "draft-deleted:$id"
    }

    data class DraftSaved(val withPictures: Boolean) : SnackbarText {
        override val key: String get() = "draft-saved:$withPictures"
    }

    data object ModeratorRoleLost : SnackbarText {
        override val key: String get() = "moderator-role-lost"
    }

    data class WatchChangeFailed(val notKept: Boolean) : SnackbarText {
        override val key: String get() = "watch-change-failed:$notKept"
    }

    data object ActionNoLongerAvailable : SnackbarText {
        override val key: String get() = "moderator-action-gone"
    }

    data object EliteLockRefused : SnackbarText {
        override val key: String get() = "elite-lock-refused"
    }

    data class ConversationActionFailed(val what: ConversationAction, val uuid: String) : SnackbarText {
        override val key: String get() = "conversation-failed:${what.name}:$uuid"
    }
}

enum class ConversationAction { Archive, Unarchive, Delete, DeleteMessage }

enum class OwnChange { PostEdited, PostDeleted, CommentEdited, CommentDeleted }

enum class RelationSubject { User, Tag }

enum class Relation { Follow, Block }

enum class SnackbarActionLabel { Retry, Undo, Show }

class SnackbarAction(val label: SnackbarActionLabel, private val block: () -> Unit) {
    private val used = AtomicBoolean(false)

    fun perform(): Boolean {
        if (!used.compareAndSet(false, true)) return false
        block()
        return true
    }
}

enum class SnackbarLength { Short, Long }

class SnackbarMessage(
    val text: SnackbarText,
    val action: SnackbarAction? = null,
    val length: SnackbarLength = SnackbarLength.Short,
) {
    val key: String get() = text.key
}
