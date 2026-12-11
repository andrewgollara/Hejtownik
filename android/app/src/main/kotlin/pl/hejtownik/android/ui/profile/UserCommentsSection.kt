package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.profile.ProfileCommentUi
import pl.hejtownik.android.profile.UserCommentsState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.android.ui.openHejtoLink
import pl.hejtownik.designsystem.component.CommentRowUi
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.HejtoLoadingIndicator
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

fun LazyListScope.userCommentRows(
    comments: UserCommentsState,
    navigation: ContentNavigation,
    actions: PostListActions,
    onLikeToggle: (commentId: String, wantsLiked: Boolean) -> Unit,
    signedIn: Boolean,
    empty: @Composable () -> Unit,
) {
    when (val load = comments.loadState) {
        FeedLoadState.Initial -> item(key = "#loading", contentType = "loading") { CommentsLoading() }
        FeedLoadState.Empty -> item(key = "#empty", contentType = "empty") { empty() }
        is FeedLoadState.Error -> item(key = "#error", contentType = "error") {
            FeedErrorState(kind = load.kind, onRetry = actions.onRetry)
        }
        FeedLoadState.Content -> {
            items(items = comments.items, key = { "comment:${it.id}" }, contentType = { "comment" }) { item ->
                val uriHandler = LocalUriHandler.current
                ProfileCommentRow(
                    item = item,
                    onOpen = { navigation.openComment(item.postSlug, item.id) },
                    onLikeToggle = onLikeToggle,
                    onLinkClick = { link -> uriHandler.openHejtoLink(link, navigation) },
                    likeHaptics = signedIn,
                )
            }
            item(key = "#footer", contentType = "footer") {
                FeedFooter(
                    appending = comments.appending,
                    appendError = comments.appendError,
                    endReached = comments.endReached,
                    onRetry = actions.onRetry,
                )
            }
        }
    }
}

fun UserCommentsState.asListState(): PostListState = PostListState(
    loadState = loadState,
    refreshing = refreshing,
    appending = appending,
    endReached = endReached,
    appendError = appendError,
    refreshError = refreshError,
)

@Composable
private fun CommentsLoading() {
    val loading = stringResource(R.string.profile_comments_loading)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = HejtoCardMetrics.loadingBlockHeight)
            .semantics {
                contentDescription = loading
                progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
            },
        contentAlignment = Alignment.Center,
    ) {
        HejtoLoadingIndicator()
    }
}

@Composable
fun ProfileCommentRow(
    item: ProfileCommentUi,
    onOpen: () -> Unit,
    onLikeToggle: (commentId: String, wantsLiked: Boolean) -> Unit,
    onLinkClick: (pl.hejtownik.designsystem.markdown.HejtoLink) -> Unit,
    modifier: Modifier = Modifier,
    likeHaptics: Boolean = true,
) {
    val label = item.postLabel.ifEmpty { stringResource(R.string.profile_comment_post_fallback) }
    val description = stringResource(R.string.profile_comment_open, label)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .padding(horizontal = HejtoSpacing.screenMargin)
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .semantics(mergeDescendants = true) { contentDescription = description },
        ) {
            Column(
                modifier = Modifier.heightIn(min = MinTouchTarget).padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = stringResource(R.string.profile_comment_post_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        HejtoCommentItem(
            row = CommentRowUi(comment = item.comment, railOwners = emptyList(), hasReplies = false, collapsed = false, hiddenReplyCount = 0),
            onLikeToggle = onLikeToggle,
            onToggleCollapse = {},
            onLinkClick = onLinkClick,
            likeHaptics = likeHaptics,
            onClick = onOpen,
            modifier = Modifier.padding(horizontal = HejtoSpacing.m),
        )
    }
}

@PreviewLightDark
@Composable
private fun ProfileCommentRowPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ProfileCommentRow(
                item = previewComment(),
                onOpen = {},
                onLikeToggle = { _, _ -> },
                onLinkClick = {},
            )
        }
    }
}

internal fun previewComment() = ProfileCommentUi(
    comment = CommentUi(
        id = "c1",
        authorName = "Autor1",
        authorAvatarUrl = null,
        timeLabel = "2 godz. temu",
        contentMarkdown = "Komentarz bezpośrednio pod wpisem",
        likeCount = 5,
        liked = false,
        depth = 0,
    ),
    postSlug = "wpis-testowy",
    postLabel = "Wpis testowy, którego początek widać nad komentarzem",
    createdAt = kotlin.time.Instant.parse("2026-12-10T10:00:00Z"),
)
