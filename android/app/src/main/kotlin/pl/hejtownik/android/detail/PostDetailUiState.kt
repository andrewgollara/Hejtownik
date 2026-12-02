package pl.hejtownik.android.detail

import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.owncontent.OwnContentUi
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.PostDetailUi

data class PostDetailUiState(
    val slug: String,
    val loadState: PostLoadState = PostLoadState.Loading,
    val post: PostDetailUi? = null,
    val refreshing: Boolean = false,
    val refreshError: FeedError? = null,
    val order: CommentOrder = DefaultCommentOrder,
    val comments: CommentsUiState = CommentsUiState(),
    val collapsed: Set<String> = emptySet(),
    val scrollRequest: ScrollRequest? = null,
    val anchor: CommentAnchor? = null,

    val unread: UnreadBarUi? = null,

    val own: OwnContentUi = OwnContentUi(),

    val pollVoting: Boolean = false,
) {

    val commentsSection: CommentsSection
        get() = when {
            post?.commentsEnabled == false && comments.items.isEmpty() -> CommentsSection.Disabled
            comments.fetch is CommentsFetch.Failed -> CommentsSection.Error(comments.fetch.kind)
            comments.fetch == CommentsFetch.Loading -> CommentsSection.Loading
            comments.items.isEmpty() -> CommentsSection.Empty
            else -> CommentsSection.Content
        }

    val contentSettled: Boolean
        get() = loadState == PostLoadState.Content && comments.fetch != CommentsFetch.Loading

    companion object {

        val DefaultCommentOrder: CommentOrder = CommentOrder.Oldest
    }
}

data class CommentAnchor(val id: Int, val commentId: String)

data class ScrollRequest(val id: Int, val target: ScrollTarget)

enum class ScrollTarget {

    CommentsStart,

    CommentsEnd,
}

sealed interface PostLoadState {
    data object Loading : PostLoadState
    data object Content : PostLoadState

    data object NotFound : PostLoadState
    data class Error(val kind: FeedError) : PostLoadState
}

data class CommentsUiState(
    val items: List<CommentUi> = emptyList(),
    val fetch: CommentsFetch = CommentsFetch.Loading,
    val appending: Boolean = false,
    val appendError: FeedError? = null,
    val endReached: Boolean = false,
)

sealed interface CommentsFetch {
    data object Loading : CommentsFetch
    data object Loaded : CommentsFetch
    data class Failed(val kind: FeedError) : CommentsFetch
}

sealed interface CommentsSection {
    data object Loading : CommentsSection
    data object Content : CommentsSection

    data object Empty : CommentsSection

    data object Disabled : CommentsSection
    data class Error(val kind: FeedError) : CommentsSection
}
