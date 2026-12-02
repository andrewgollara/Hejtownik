package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoLinkCard(
    link: LinkBlockUi,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.ds_link_open, link.title?.takeIf { it.isNotBlank() } ?: link.host)

    val faviconUrl = previewPictureUrl(link.faviconUrl, link.otherSiteFaviconUrl, LocalLoadPreviewsFromOtherSites.current)
    Surface(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
            },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.m),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        ) {
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = HejtoIcons.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp),
                )
                if (faviconUrl != null) {
                    AsyncImage(
                        model = faviconUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(28.dp).clip(MaterialTheme.shapes.extraSmall),
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                if (!link.title.isNullOrBlank()) {
                    Text(
                        text = link.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = link.host,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun HejtoOfferCard(
    offer: OfferBlockUi,
    onOpenStore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
            offer.price?.let { PriceRow(price = it) }
            if (!offer.storeUrl.isNullOrBlank()) {
                val description = offer.storeHost?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.ds_offer_open_described, it) }
                FilledTonalButton(
                    onClick = onOpenStore,
                    modifier = Modifier
                        .heightIn(min = MinTouchTarget)
                        .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
                ) {
                    Text(stringResource(R.string.ds_offer_open))
                    if (!offer.storeHost.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.ds_offer_store_suffix, offer.storeHost),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = HejtoSpacing.s).clearAndSetSemantics { },
                        )
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoDetailBlocksPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                sampleLinkDetail.link?.let { HejtoLinkCard(link = it, onClick = {}) }
                sampleLinkDetail.link?.let { HejtoLinkCard(link = it.copy(title = null), onClick = {}) }
                sampleOfferDetail.offer?.let { HejtoOfferCard(offer = it, onOpenStore = {}) }
            }
        }
    }
}
