package pl.hejtownik.android.ui.detail

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.comment.CommentComposerUiState
import pl.hejtownik.android.comment.ComposerMode
import pl.hejtownik.android.comment.ReplyTarget
import pl.hejtownik.android.detail.CommentsFetch
import pl.hejtownik.android.detail.CommentsUiState
import pl.hejtownik.android.detail.PostDetailUiState
import pl.hejtownik.android.detail.PostLoadState
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.core.repo.CommentOrder
import pl.hejtownik.designsystem.component.PostDetailUi
import pl.hejtownik.designsystem.component.sampleComments
import pl.hejtownik.designsystem.component.sampleLinkDetail
import pl.hejtownik.designsystem.component.sampleMaskedDetail
import pl.hejtownik.designsystem.component.sampleOfferDetail
import pl.hejtownik.designsystem.component.samplePostDetail
import pl.hejtownik.designsystem.theme.HejtownikTheme

private fun loaded(
    post: PostDetailUi,
    comments: CommentsUiState = CommentsUiState(items = sampleComments, fetch = CommentsFetch.Loaded, endReached = true),
    collapsed: Set<String> = emptySet(),
) = PostDetailUiState(
    slug = "ala-ma-kota",
    loadState = PostLoadState.Content,
    post = post,
    comments = comments,
    collapsed = collapsed,
)

@Composable
private fun Screen(state: PostDetailUiState, bar: CommentComposerUiState = CommentComposerUiState()) {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            PostDetailContent(
                state = state,
                commentArea = { CommentBar(state = bar, onDraftChange = {}, onSend = {}, onClearReply = {}, onRequireLogin = {}) },
                onReply = { _, _ -> },
                onScrollHandled = {},
                onBack = {},
                navigation = ContentNavigation.None,
                onLikeToggle = {},
                onFavoriteToggle = {},
                onFollowToggle = {},
                onCommentLikeToggle = { _, _ -> },
                onToggleCollapse = {},
                onOrderChange = {},
                onReveal = {},
                onRefresh = {},
                onRetry = {},
                onLoadMore = {},
                onResume = {},
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun PostDetailPreview() = Screen(loaded(samplePostDetail))

@PreviewLightDark
@Composable
private fun PostDetailCollapsedPreview() = Screen(loaded(samplePostDetail, collapsed = setOf("c1")))

@PreviewLightDark
@Composable
private fun PostDetailLinkPreview() = Screen(loaded(sampleLinkDetail))

@PreviewLightDark
@Composable
private fun PostDetailOfferPreview() = Screen(loaded(sampleOfferDetail, comments = CommentsUiState(fetch = CommentsFetch.Loaded, endReached = true)))

@PreviewLightDark
@Composable
private fun PostDetailMaskedPreview() = Screen(loaded(sampleMaskedDetail))

@PreviewLightDark
@Composable
private fun PostDetailLoadingPreview() = Screen(PostDetailUiState(slug = "ala-ma-kota"))

@PreviewLightDark
@Composable
private fun PostDetailNotFoundPreview() = Screen(PostDetailUiState(slug = "ala-ma-kota", loadState = PostLoadState.NotFound))

@PreviewLightDark
@Composable
private fun PostDetailErrorPreview() =
    Screen(PostDetailUiState(slug = "ala-ma-kota", loadState = PostLoadState.Error(FeedError.Network)))

@PreviewLightDark
@Composable
private fun PostDetailCommentsLoadingPreview() =
    Screen(loaded(samplePostDetail, comments = CommentsUiState()).copy(order = CommentOrder.MostLiked))

@PreviewLightDark
@Composable
private fun PostDetailCommentsErrorPreview() =
    Screen(loaded(samplePostDetail, comments = CommentsUiState(fetch = CommentsFetch.Failed(FeedError.Server))))

@PreviewLightDark
@Composable
private fun PostDetailCommentsDisabledPreview() = Screen(
    loaded(
        samplePostDetail.copy(commentsEnabled = false),
        comments = CommentsUiState(fetch = CommentsFetch.Loaded, endReached = true),
    ),
)

@PreviewLightDark
@PreviewFontScale
@Composable
private fun PostDetailGuestBarPreview() = Screen(loaded(samplePostDetail), CommentComposerUiState(mode = ComposerMode.LoginRequired))

@PreviewLightDark
@Composable
private fun PostDetailReplyingPreview() = Screen(
    loaded(samplePostDetail),
    CommentComposerUiState(draft = "Zgadzam się w całej rozciągłości.", replyTo = ReplyTarget("c1", "jan_kowalski")),
)

@PreviewLightDark
@Composable
private fun PostDetailSendingPreview() = Screen(
    loaded(samplePostDetail),
    CommentComposerUiState(draft = "Wysyłam ten komentarz.", sending = true),
)

@PreviewLightDark
@Composable
private fun PostDetailFavoritedPreview() = Screen(loaded(samplePostDetail.copy(favorited = true, followed = true, liked = true)))

@PreviewLightDark
@Composable
private fun PostDetailLikesAndFavoritesOffPreview() =
    Screen(loaded(samplePostDetail.copy(likesEnabled = false, favoritesEnabled = false)))
