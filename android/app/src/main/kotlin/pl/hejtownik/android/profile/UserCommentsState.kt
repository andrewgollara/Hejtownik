package pl.hejtownik.android.profile

import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.designsystem.component.CommentUi
import kotlin.time.Instant

data class ProfileCommentUi(
    val comment: CommentUi,
    val postSlug: String,
    val postLabel: String,
    val createdAt: Instant,
) {
    val id: String get() = comment.id
}

data class UserCommentsState(
    val items: List<ProfileCommentUi> = emptyList(),
    val loadState: FeedLoadState = FeedLoadState.Initial,
    val refreshing: Boolean = false,
    val appending: Boolean = false,
    val endReached: Boolean = false,
    val appendError: FeedError? = null,
    val refreshError: FeedError? = null,
)
