@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.HejtoMarkdown
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
internal fun HejtoCardAuthorRow(
    post: PostCardUi,
    onAuthorClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    avatarModifier: Modifier = Modifier,
) {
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
        surface = MaterialTheme.colorScheme.surface,
        modifier = modifier,
        avatarModifier = avatarModifier,
    )
}

@Composable
internal fun HejtoAuthorRow(
    name: String,
    avatarUrl: String?,
    sponsor: Boolean,
    exSponsor: Boolean,
    rank: String?,
    rankRgb: Int?,
    meta: String,
    onAuthorClick: (() -> Unit)?,
    surface: Color,
    modifier: Modifier = Modifier,
    avatarModifier: Modifier = Modifier,
) {
    val look = LocalHejtoLook.current
    val shownRank = rank?.takeIf { look.showRankBadges }
    val rgb = rankRgb.takeIf { shownRank != null }
    val clickModifier = if (onAuthorClick != null) {
        Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = stringResource(R.string.ds_open_author_profile), role = Role.Button, onClick = onAuthorClick)
    } else {
        Modifier
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .then(clickModifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {

        RankRingAvatar(
            imageUrl = avatarUrl,
            name = name,
            ringColor = rgb?.let { rankColorOn(it, surface, RankRingMinContrast) },
            modifier = avatarModifier,
        )
        Column(Modifier.weight(1f)) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                HejtoAuthorName(
                    name = name,
                    sponsor = sponsor,
                    exSponsor = exSponsor,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                )
                if (shownRank != null) {
                    val rankInk = if (rgb != null) rankColorOn(rgb, surface, RankTextMinContrast) else MaterialTheme.colorScheme.onSurfaceVariant
                    val spoken = stringResource(R.string.ds_rank_description, shownRank)
                    Text(
                        text = shownRank,
                        style = MaterialTheme.typography.labelMedium,
                        color = rankInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
                    )
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun RankRingAvatar(
    imageUrl: String?,
    name: String,
    ringColor: Color?,
    modifier: Modifier = Modifier,
    size: Dp = HejtoCardMetrics.avatar,
) {
    val shape = LocalHejtoLook.current.avatarShape.shape
    val ring = if (ringColor != null) Modifier.border(HejtoCardMetrics.rankRing, ringColor, shape) else Modifier
    Box(modifier.then(ring).padding(HejtoCardMetrics.rankRing + HejtoCardMetrics.rankRingGap)) {
        Avatar(imageUrl = imageUrl, name = name, size = size, decorative = true)
    }
}

@Composable
internal fun HejtoHashtagLine(
    tags: List<String>,
    onTagClick: (String) -> Unit,
    startPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val openTag = stringResource(R.string.ds_open_tag)
    val scroll = rememberScrollState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)

            .padding(start = startPadding - HejtoSpacing.s, end = startPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (tag in tags) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = MinTouchTarget, minHeight = MinTouchTarget)
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = openTag, role = Role.Button) { onTagClick(tag) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ds_tag_label, tag),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = HejtoSpacing.s),
                )
            }
        }
    }
}

@Composable
internal fun HejtoCardExcerpt(markdown: String, onLinkClick: (HejtoLink) -> Unit, modifier: Modifier = Modifier) {
    val typography = MaterialTheme.typography
    val cardTypography = remember(typography) { typography.copy(bodyLarge = typography.bodyMedium) }
    val density = LocalDensity.current

    val measurer = rememberTextMeasurer()
    val lineStyle = typography.bodyMedium
    val lineHeightPx = remember(lineStyle, density) { measurer.measure("Ag", lineStyle).size.height.toFloat() }
    val maxHeightPx = lineHeightPx * HejtoCardMetrics.ExcerptMaxLines + with(density) { HejtoSpacing.xs.toPx() }
    val card = MaterialTheme.colorScheme.surface

    val cut = remember { CutFlag() }
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = cardTypography,
        motionScheme = MaterialTheme.motionScheme,
    ) {
        Box(
            modifier
                .fillMaxWidth()

                .clipToBounds()
                .drawWithContent {
                    drawContent()
                    if (cut.hidesText) {
                        val fade = lineHeightPx * HejtoCardMetrics.ExcerptFadeLineShare
                        drawRect(
                            brush = Brush.verticalGradient(colors = listOf(Color.Transparent, card), startY = size.height - fade, endY = size.height),
                            topLeft = Offset(0f, size.height - fade),
                            size = Size(size.width, fade),
                        )
                    }
                }
                .layout { measurable, constraints ->

                    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    cut.hidesText = placeable.height > maxHeightPx
                    layout(placeable.width, minOf(placeable.height, maxHeightPx.toInt())) { placeable.place(0, 0) }
                },
        ) {
            HejtoMarkdown(content = markdown, onLinkClick = onLinkClick, modifier = Modifier.fillMaxWidth())
        }
    }
}

private class CutFlag {
    var hidesText: Boolean = false
}
