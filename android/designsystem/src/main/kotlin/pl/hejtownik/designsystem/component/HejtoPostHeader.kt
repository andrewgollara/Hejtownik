@file:OptIn(ExperimentalLayoutApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun HejtoPostHeader(
    post: PostDetailUi,
    modifier: Modifier = Modifier,
    titleModifier: Modifier = Modifier,
    onAuthorClick: (() -> Unit)? = null,
    avatarModifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
        val meta = listOfNotNull(post.communityName?.takeIf { it.isNotBlank() }, post.timeLabel)
            .joinToString(stringResource(R.string.ds_meta_separator))
        HejtoAuthorRow(
            name = post.authorName,
            avatarUrl = post.authorAvatarUrl,
            sponsor = post.authorSponsor,
            exSponsor = post.authorExSponsor,
            rank = post.authorRank,
            rankRgb = post.authorRankColorRgb,
            meta = meta,
            onAuthorClick = onAuthorClick,
            surface = MaterialTheme.colorScheme.background,
            avatarModifier = avatarModifier,
        )
        HejtoModerationMarks(note = post.moderationNote, deleted = post.deletedNotice)
        if (post.kind != PostCardKind.Discussion || post.title.isNotBlank()) {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                PostKindLabel(kind = post.kind)
                if (post.title.isNotBlank()) {
                    Text(
                        text = post.title,
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = titleModifier.semantics { heading() },
                    )
                }
            }
        }
    }
}

@Composable
fun HejtoTagLabels(tags: List<String>, modifier: Modifier = Modifier, onTagClick: ((String) -> Unit)? = null) {
    if (tags.isEmpty()) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        val openTag = stringResource(R.string.ds_open_tag)
        for (tag in tags) {
            if (onTagClick != null) {
                TagChip(tag = tag, onClick = { onTagClick(tag) }, onClickLabel = openTag)
            } else {
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        text = stringResource(R.string.ds_tag_label, tag),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s),
                    )
                }
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoPostHeaderPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l)) {
                HejtoPostHeader(post = samplePostDetail)
                HejtoPostHeader(post = sampleArticleDetail)
                HejtoPostHeader(post = samplePostDetail, onAuthorClick = {})
                HejtoTagLabels(tags = samplePostDetail.tags)
                HejtoTagLabels(tags = samplePostDetail.tags, onTagClick = {})
            }
        }
    }
}
