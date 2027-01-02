package pl.hejtownik.android.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.search.ResultListState
import pl.hejtownik.android.search.SearchTab
import pl.hejtownik.android.search.UserListState
import pl.hejtownik.android.search.UserResultUi
import pl.hejtownik.android.ui.common.LoadNextNearTheEnd
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.android.ui.feed.FeedEmptyState
import pl.hejtownik.android.ui.feed.FeedErrorState
import pl.hejtownik.android.ui.feed.FeedFooter
import pl.hejtownik.android.ui.feed.FeedRefreshErrorBar
import pl.hejtownik.android.ui.profile.RankChip
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.component.HejtoAuthorName
import pl.hejtownik.designsystem.component.HejtoPullToRefresh
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.component.VerifiedMark
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.compactCount
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp

@Composable
fun UserResultsList(
    list: UserListState,
    query: String,
    onOpenProfile: (username: String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SearchResultsList(
        list = list,
        loadingDescription = stringResource(R.string.search_loading_users),
        emptyTitle = stringResource(R.string.search_empty_users_title),
        emptyBody = stringResource(R.string.search_empty_users_body, query),
        keyOf = { it.username.lowercase() },
        contentType = "user",
        onRefresh = onRefresh,
        onRetry = onRetry,
        onLoadNext = onLoadNext,
        modifier = modifier,
    ) { user -> UserResultRow(user = user, onClick = { onOpenProfile(user.username) }) }
}

@Composable
internal fun <R> SearchResultsList(
    list: ResultListState<R>,
    loadingDescription: String,
    emptyTitle: String,
    emptyBody: String,
    keyOf: (R) -> String,
    contentType: String,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    modifier: Modifier = Modifier,
    row: @Composable (R) -> Unit,
) {
    when (val load = list.loadState) {
        FeedLoadState.Initial -> LoadingPanel(description = loadingDescription, modifier = modifier)
        FeedLoadState.Empty -> FeedEmptyState(onRefresh = onRefresh, modifier = modifier, title = emptyTitle, body = emptyBody)
        is FeedLoadState.Error -> FeedErrorState(kind = load.kind, onRetry = onRetry, modifier = modifier)
        FeedLoadState.Content -> {
            val listState = rememberLazyListState()
            LoadNextNearTheEnd(listState, listOf(list.items.size, list.appending, list.appendError, list.loadState), onLoadNext)
            HejtoPullToRefresh(isRefreshing = list.refreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)) {
                    list.refreshError?.let { kind ->
                        item(key = "#refresh-error", contentType = "refresh-error") {
                            FeedRefreshErrorBar(kind = kind, onRetry = onRetry, modifier = Modifier.padding(horizontal = SideMargin, vertical = 4.dp))
                        }
                    }
                    items(items = list.items, key = keyOf, contentType = { contentType }) { item -> row(item) }
                    item(key = "#footer", contentType = "footer") {
                        FeedFooter(appending = list.appending, appendError = list.appendError, endReached = list.endReached, onRetry = onRetry)
                    }
                }
            }
        }
    }
}

@Composable
fun UserResultRow(user: UserResultUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val open = stringResource(R.string.search_user_open, user.username)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = open, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(imageUrl = user.avatarUrl, name = user.username, size = 48.dp, decorative = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HejtoAuthorName(
                    name = user.username,
                    sponsor = user.sponsor,
                    exSponsor = user.exSponsor,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (user.verified) VerifiedMark(decorative = true)
            }
            if (user.rank != null) RankChip(rank = user.rank, colorHex = user.rankColorHex)
            if (user.description != null) {
                Text(
                    text = user.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (user.postCount > 0) {
                Text(
                    text = stringResource(R.string.search_user_posts, compactCount(user.postCount)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun SearchHintPanel(hasRecent: Boolean, modifier: Modifier = Modifier) {


    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HejtoState(
            kind = HejtoStateKind.Waiting,
            title = stringResource(R.string.search_hint_title),
            body = stringResource(R.string.search_hint_body),
        )
        if (hasRecent) {
            Text(
                text = stringResource(R.string.search_recent_privacy),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = HejtoSpacing.xxl, vertical = HejtoSpacing.s),
            )
        }
    }
}

@Composable
fun SearchTooShortPanel(modifier: Modifier = Modifier, tab: SearchTab = SearchTab.Posts) {
    val body = when (tab) {
        SearchTab.Communities -> R.string.search_communities_short_body
        SearchTab.Tags -> R.string.search_tags_short_body
        else -> R.string.search_posts_short_body
    }
    Column(modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        HejtoState(
            kind = HejtoStateKind.Waiting,
            title = stringResource(R.string.search_posts_short_title),
            body = stringResource(body),
        )
    }
}

private val RecentChipMaxWidth = HejtoSpacing.xxxl * 4

@Composable
fun RecentSearchChips(
    recent: List<String>,
    onPick: (String) -> Unit,
    onForget: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (recent.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.search_recent_heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = HejtoSpacing.screenMargin, top = HejtoSpacing.s).semantics { heading() },
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin),
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.chipGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(items = recent, key = { it.lowercase() }, contentType = { "recent" }) { query ->
                RecentChip(query = query, onPick = { onPick(query) }, onForget = { onForget(query) })
            }
            item(key = "#clear", contentType = "clear") {
                TextButton(onClick = onClear, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(R.string.search_recent_clear))
                }
            }
        }
    }
}

@Composable
private fun RecentChip(query: String, onPick: () -> Unit, onForget: () -> Unit) {
    val again = stringResource(R.string.search_recent_use, query)
    val forget = stringResource(R.string.search_recent_forget, query)
    Row(
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .widthIn(max = RecentChipMaxWidth)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = query,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f, fill = false)
                .heightIn(min = MinTouchTarget)
                .clickable(onClickLabel = again, role = Role.Button, onClick = onPick)
                .padding(start = HejtoSpacing.l, end = HejtoSpacing.s)
                .wrapContentHeight(Alignment.CenterVertically),
        )
        IconButton(onClick = onForget) {
            Icon(HejtoIcons.Close, contentDescription = forget, modifier = Modifier.size(HejtoSpacing.l + HejtoSpacing.xs))
        }
    }
}
