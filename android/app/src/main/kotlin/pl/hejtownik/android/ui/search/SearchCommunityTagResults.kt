package pl.hejtownik.android.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.search.CommunityResultUi
import pl.hejtownik.android.search.ResultListState
import pl.hejtownik.android.search.TagResultUi
import pl.hejtownik.android.ui.community.communityMembersRes
import pl.hejtownik.android.ui.community.communityPostsRes
import pl.hejtownik.designsystem.component.Avatar
import pl.hejtownik.designsystem.text.compactCount
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val SideMargin = 16.dp

@Composable
fun CommunityResultsList(
    list: ResultListState<CommunityResultUi>,
    query: String,
    onOpenCommunity: (slug: String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SearchResultsList(
        list = list,
        loadingDescription = stringResource(R.string.search_loading_communities),
        emptyTitle = stringResource(R.string.search_empty_communities_title),
        emptyBody = stringResource(R.string.search_empty_communities_body, query),
        keyOf = { it.slug.lowercase() },
        contentType = "community",
        onRefresh = onRefresh,
        onRetry = onRetry,
        onLoadNext = onLoadNext,
        modifier = modifier,
    ) { community -> CommunityResultRow(community = community, onClick = { onOpenCommunity(community.slug) }) }
}

@Composable
fun TagResultsList(
    list: ResultListState<TagResultUi>,
    query: String,
    onOpenTag: (name: String) -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onLoadNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SearchResultsList(
        list = list,
        loadingDescription = stringResource(R.string.search_loading_tags),
        emptyTitle = stringResource(R.string.search_empty_tags_title),
        emptyBody = stringResource(R.string.search_empty_tags_body, query),
        keyOf = { it.name.lowercase() },
        contentType = "tag",
        onRefresh = onRefresh,
        onRetry = onRetry,
        onLoadNext = onLoadNext,
        modifier = modifier,
    ) { tag -> TagResultRow(tag = tag, onClick = { onOpenTag(tag.name) }) }
}

@Composable
fun CommunityResultRow(community: CommunityResultUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val open = stringResource(R.string.communities_open, community.name)
    val members = stringResource(communityMembersRes(community.members), compactCount(community.members))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = open, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Avatar(imageUrl = community.avatarUrl, name = community.name, size = 48.dp, decorative = true)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = community.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = community.category?.let { stringResource(R.string.search_community_meta, members, it) } ?: members,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun TagResultRow(tag: TagResultUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val open = stringResource(R.string.search_tag_open, tag.name)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clickable(onClickLabel = open, role = Role.Button, onClick = onClick)
            .padding(horizontal = SideMargin, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(text = stringResource(R.string.search_tag_name, tag.name), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            text = stringResource(communityPostsRes(tag.posts), compactCount(tag.posts)),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
