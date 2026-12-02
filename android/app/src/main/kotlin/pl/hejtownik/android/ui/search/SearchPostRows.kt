package pl.hejtownik.android.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedItem
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.android.search.highlightRanges
import pl.hejtownik.android.search.plainExcerpt
import pl.hejtownik.android.search.snippetAround
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.FeedRefreshErrorBar
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.pillCount
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.MinTouchTarget

private const val SnippetChars = 140

@Composable
fun PostResultsList(
    list: PostListState,
    query: String,
    onOpenPost: (slug: String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    onResume: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LifecycleResumeEffect(Unit) {
        onResume()
        onPauseOrDispose {}
    }
    when (val load = list.loadState) {
        FeedLoadState.Initial -> LoadingPanel(description = stringResource(R.string.feed_loading), modifier = modifier)
        FeedLoadState.Empty -> FeedEmptyState(
            onRefresh = onRefresh,
            modifier = modifier,
            title = stringResource(R.string.search_empty_posts_title),
            body = stringResource(R.string.search_empty_posts_body, query),
        )
        is FeedLoadState.Error -> FeedErrorState(kind = load.kind, onRetry = onRetry, modifier = modifier)
        FeedLoadState.Content -> {
            val listState = rememberLazyListState()
            LoadNextNearTheEnd(listState, listOf(list.items.size, list.appending, list.appendError, list.loadState), onLoadNext)
            HejtoPullToRefresh(isRefreshing = list.refreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = HejtoSpacing.l),
                ) {
                    list.refreshError?.let { kind ->
                        item(key = "#refresh-error", contentType = "refresh-error") {
                            FeedRefreshErrorBar(
                                kind = kind,
                                onRetry = onRetry,
                                modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.xs),
                            )
                        }
                    }
                    items(items = list.items, key = { it.slug }, contentType = { "post" }) { item ->
                        PostResultRow(item = item, query = query, onClick = { onOpenPost(item.slug) })
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                    item(key = "#footer", contentType = "footer") {
                        FeedFooter(appending = list.appending, appendError = list.appendError, endReached = list.endReached, onRetry = onRetry)
                    }
                }
            }
        }
    }
}

@Composable
fun PostResultRow(item: FeedItem, query: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val card = item.card
    val masked = card.maskReason != null
    val title = card.title.trim()
    val snippet = remember(card.excerptMarkdown, query, masked) {
        if (masked) "" else snippetAround(plainExcerpt(card.excerptMarkdown), query, SnippetChars)
    }
    val showCounters = LocalHejtoLook.current.showCounters
    val likes = pillCount(card.likeCount, showCounters)
    val comments = pillCount(card.commentCount, showCounters)
    val spokenLikes = if (card.likeCount > 0 && showCounters) {
        polishPluralString(card.likeCount, R.string.search_post_likes_one, R.string.search_post_likes_few, R.string.search_post_likes_many)
    } else {
        null
    }
    val spokenComments = if (card.commentCount > 0 && showCounters) {
        polishPluralString(card.commentCount, R.string.search_post_comments_one, R.string.search_post_comments_few, R.string.search_post_comments_many)
    } else {
        null
    }
    val open = stringResource(R.string.search_post_open)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = open, role = Role.Button, onClick = onClick)
            .padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.m),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            if (title.isNotEmpty()) {
                Text(
                    text = highlighted(title, query, MaterialTheme.colorScheme.onSurface),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            when {
                masked -> Text(
                    text = card.maskReason.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                snippet.isNotEmpty() -> Text(
                    text = highlighted(snippet, query, MaterialTheme.colorScheme.onSurfaceVariant),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (title.isEmpty()) 3 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            val spoken = listOfNotNull(card.authorName, card.timeLabel, spokenLikes, spokenComments).joinToString(", ")
            Row(
                modifier = Modifier.semantics { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.search_post_meta, card.authorName, card.timeLabel),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).clearAndSetSemantics {},
                )
                Counter(HejtoIcons.Heart, likes)
                Counter(HejtoIcons.Comment, comments)
            }
        }
        if (!masked && card.imageUrl != null) {
            AsyncImage(
                model = card.imageUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(HejtoCardMetrics.resultThumbnail).clip(MaterialTheme.shapes.small),
            )
        }
    }
}

@Composable
private fun Counter(icon: ImageVector, text: String?) {
    if (text == null) return
    Spacer(Modifier.size(HejtoSpacing.m))
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(HejtoSpacing.l).clearAndSetSemantics {},
    )
    Spacer(Modifier.size(HejtoSpacing.xs))
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

@Composable
private fun highlighted(text: String, query: String, base: Color): AnnotatedString {
    val markColor = MaterialTheme.colorScheme.onSecondaryContainer
    val markBackground = MaterialTheme.colorScheme.secondaryContainer
    return remember(text, query, base, markColor, markBackground) {
        buildAnnotatedString {
            append(text)
            addStyle(SpanStyle(color = base), 0, text.length)
            for (range in highlightRanges(text, query)) {
                addStyle(SpanStyle(color = markColor, background = markBackground, fontWeight = FontWeight.Bold), range.first, range.last + 1)
            }
        }
    }
}
