package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

const val MediaAspectRatio: Float = 16f / 9f

private val PlayBadgeSize = 56.dp

@Composable
private fun PlayBadge(modifier: Modifier = Modifier, size: Dp = PlayBadgeSize) {
    Surface(
        modifier = modifier.size(size),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.65f),
        contentColor = Color.White,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = HejtoIcons.Play, contentDescription = null, modifier = Modifier.size(size / 2))
        }
    }
}

@Composable
fun HejtoVideoThumbnail(
    thumbnailUrl: String?,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.ds_video_play)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(MediaAspectRatio)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onPlay)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (!thumbnailUrl.isNullOrBlank()) {
            HejtoPicture(
                model = thumbnailUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                retryable = false,
                modifier = Modifier.matchParentSize(),
            )
        }
        PlayBadge()
    }
}

@Composable
fun HejtoLinkPreviewCard(
    preview: MediaUi.LinkPreview,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playsInline: Boolean = false,
    descriptionMaxLines: Int = 2,
    number: Int? = null,
) {
    val baseName = previewSpokenName(preview.title, preview.host, stringResource(R.string.ds_spoken_separator))
    val name = if (number != null) stringResource(R.string.ds_media_numbered, baseName, number) else baseName
    val described = when {
        playsInline -> stringResource(R.string.ds_media_play_described, name)
        preview.showPlayBadge -> stringResource(R.string.ds_media_open_video_described, name)
        else -> stringResource(R.string.ds_link_open, name)
    }

    val anySiteAllowed = LocalLoadPreviewsFromOtherSites.current
    val imageUrl = previewPictureUrl(preview.imageUrl, preview.otherSiteImageUrl, anySiteAllowed)
    val faviconUrl = previewPictureUrl(preview.faviconUrl, preview.otherSiteFaviconUrl, anySiteAllowed)
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .semantics(mergeDescendants = true) {
                contentDescription = described
                role = Role.Button
            },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column {
            if (imageUrl != null) {
                Box(Modifier.fillMaxWidth().aspectRatio(MediaAspectRatio), contentAlignment = Alignment.Center) {
                    HejtoPicture(
                        model = imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        retryable = false,
                        modifier = Modifier.matchParentSize(),
                    )
                    if (preview.showPlayBadge) PlayBadge()
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.m),
                verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
            ) {
                if (!preview.title.isNullOrBlank()) {
                    Text(
                        text = preview.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!preview.description.isNullOrBlank()) {
                    Text(
                        text = preview.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = descriptionMaxLines.coerceAtLeast(1),
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
                ) {
                    Box(Modifier.size(18.dp), contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (preview.showPlayBadge && imageUrl == null) HejtoIcons.Play else HejtoIcons.Link,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        if (faviconUrl != null) {
                            AsyncImage(
                                model = faviconUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(18.dp).clip(MaterialTheme.shapes.extraSmall),
                            )
                        }
                    }
                    Text(
                        text = previewSourceLabel(preview.site, preview.host, stringResource(R.string.ds_meta_separator)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (preview.showPlayBadge) {
                        Text(
                            text = stringResource(R.string.ds_media_play_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun HejtoStaticMedia(media: MediaUi, modifier: Modifier = Modifier) {
    when (media) {
        is MediaUi.UploadedVideo -> HejtoVideoThumbnail(thumbnailUrl = media.thumbnailUrl, onPlay = {}, modifier = modifier)
        is MediaUi.LinkPreview -> HejtoLinkPreviewCard(preview = media, onClick = {}, modifier = modifier)
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoMediaPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                for (media in sampleMedia) HejtoStaticMedia(media)
            }
        }
    }
}
