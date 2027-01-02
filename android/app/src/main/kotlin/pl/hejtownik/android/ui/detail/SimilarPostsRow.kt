package pl.hejtownik.android.ui.detail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.android.detail.SimilarPostUi
import pl.hejtownik.designsystem.theme.HejtoSpacing

@Composable
fun SimilarPostsRow(
    items: List<SimilarPostUi>,
    onOpenPost: (slug: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(vertical = HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.similar_posts_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = HejtoSpacing.screenMargin).semantics { heading() },
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max).padding(horizontal = HejtoSpacing.screenMargin),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items.forEach { item -> key(item.slug) { SimilarPostCard(item, onClick = { onOpenPost(item.slug) }) } }
        }
    }
}

@Composable
private fun SimilarPostCard(item: SimilarPostUi, onClick: () -> Unit) {
    val spoken = stringResource(R.string.similar_post_described, item.title, item.communityName.orEmpty(), item.likeCount)
    Card(
        modifier = Modifier.width(200.dp).fillMaxHeight().clickable(role = Role.Button, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = spoken },
    ) {
        item.imageUrl?.let { url ->
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f))
        }
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            item.communityName?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            Text(stringResource(R.string.similar_post_likes, item.likeCount), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
