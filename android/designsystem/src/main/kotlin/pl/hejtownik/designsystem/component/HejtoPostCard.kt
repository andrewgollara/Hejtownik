@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImagePainter
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.text.cleanExcerpt
import pl.hejtownik.designsystem.text.compactCount
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoPostCard(
    post: PostCardUi,
    onClick: () -> Unit,
    onLikeToggle: (Boolean) -> Unit,
    onTagClick: (String) -> Unit,
    onLinkClick: (HejtoLink) -> Unit,
    modifier: Modifier = Modifier,
    onAuthorClick: (() -> Unit)? = null,
    onRevealMasked: () -> Unit = {},
    titleModifier: Modifier = Modifier,
    imageModifier: Modifier = Modifier,
    onFavoriteToggle: ((Boolean) -> Unit)? = null,
    onFollowToggle: ((Boolean) -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    mediaContent: @Composable (MediaUi) -> Unit = { HejtoStaticMedia(it) },
    avatarModifier: Modifier = Modifier,
    likeHaptics: Boolean = true,
    onShowReactions: (() -> Unit)? = null,
    onSummon: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    val openPost = stringResource(R.string.ds_open_post)
    val feedback = LocalHapticFeedback.current
    val likeOnDoubleTap = LocalHejtoLook.current.doubleTapLike && post.likesEnabled && post.maskReason == null

    TapCard(
        onClick = onClick,
        onDoubleTap = if (likeOnDoubleTap && !post.liked) {
            {
                if (likeHaptics) feedback.performHapticFeedback(HapticFeedbackType.ToggleOn)
                onLikeToggle(true)
            }
        } else if (likeOnDoubleTap) {
            {}
        } else {
            null
        },
        onLongPress = if (post.maskReason == null && post.likesEnabled) onShowReactions else null,
        longPressLabel = stringResource(R.string.ds_who_reacted),
        openLabel = openPost,

        modifier = modifier.fillMaxWidth().semantics { semanticsOnClick(label = openPost, action = null) },
    ) {
        val look = LocalHejtoLook.current
        val density = look.density
        val padding = density.cardPadding
        val gap = density.blockGap
        val masked = post.maskReason != null


        val showsLinkHost = !masked && !post.linkIsPreviewed && post.kind == PostCardKind.Link && !post.linkHost.isNullOrBlank()
        val showsPrice = !masked && post.kind == PostCardKind.Offer && post.price != null
        val hasExtras = !masked && (post.media.isNotEmpty() || showsLinkHost || showsPrice)
        Column {
            Column(
                modifier = Modifier.padding(start = padding, end = padding, top = padding),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                HejtoCardAuthorRow(post = post, onAuthorClick = onAuthorClick, avatarModifier = avatarModifier)
                HejtoModerationMarks(note = post.moderationNote, deleted = post.deletedNotice)

                if (post.kind != PostCardKind.Discussion || post.title.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                        PostKindLabel(kind = post.kind)
                        if (post.title.isNotBlank()) {
                            Text(
                                text = post.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = HejtoCardMetrics.TitleMaxLines,
                                overflow = TextOverflow.Ellipsis,
                                modifier = titleModifier,
                            )
                        }
                    }
                }

                val maskReason = post.maskReason
                if (maskReason != null) {
                    HejtoMaskedPanel(reason = maskReason, onReveal = onRevealMasked)
                } else {
                    val excerpt = remember(post.excerptMarkdown) { cleanExcerpt(post.excerptMarkdown) }
                    if (excerpt.isNotBlank()) HejtoCardExcerpt(markdown = excerpt, onLinkClick = onLinkClick)
                }
            }


            if (!masked && !post.imageUrl.isNullOrBlank()) {
                CardPicture(url = post.imageUrl, natural = look.naturalFeedImages, modifier = imageModifier.padding(top = gap))
            }

            if (hasExtras) {
                Column(
                    modifier = Modifier.padding(start = padding, end = padding, top = gap),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    for (media in post.media) {
                        key(media.key) { mediaContent(media) }
                    }


                    if (showsLinkHost) LinkHostRow(host = post.linkHost.orEmpty())
                    if (showsPrice) post.price?.let { PriceRow(price = it) }
                }
            }


            if (post.tags.isNotEmpty()) {
                HejtoHashtagLine(tags = post.tags, onTagClick = onTagClick, startPadding = padding, modifier = Modifier.padding(top = HejtoSpacing.xs))
            }
            HejtoCardActionRow(
                post = post,
                onLikeToggle = onLikeToggle,
                likeHaptics = likeHaptics,
                onShowReactions = onShowReactions,
                onCommentsClick = onClick,
                onShare = onShare,
                onFavoriteToggle = onFavoriteToggle,
                onFollowToggle = onFollowToggle,
                onSummon = onSummon,
                onHide = onHide,
                modifier = Modifier
                    .padding(start = padding, end = padding, bottom = padding - HejtoSpacing.xs)
                    .then(if (post.tags.isEmpty()) Modifier.padding(top = gap - HejtoSpacing.xs) else Modifier),
            )
        }
    }
}

@Composable
private fun TapCard(
    onClick: () -> Unit,
    onDoubleTap: (() -> Unit)?,
    onLongPress: (() -> Unit)?,
    longPressLabel: String,
    openLabel: String,
    modifier: Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val colors = HejtoCardDefaults.colors()
    val elevation = HejtoCardDefaults.elevation()
    val border = HejtoCardDefaults.border()
    if (onDoubleTap == null && onLongPress == null) {
        Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, elevation = elevation, border = border, content = content)
    } else {
        Card(



            modifier = modifier
                .clip(shape)
                .combinedClickable(
                    onClickLabel = openLabel,
                    onLongClickLabel = if (onLongPress != null) longPressLabel else null,
                    onLongClick = onLongPress,
                    onDoubleClick = onDoubleTap,
                    onClick = onClick,
                ),
            shape = shape,
            colors = colors,
            elevation = elevation,
            border = border,
            content = content,
        )
    }
}

@Composable
private fun CardPicture(url: String, natural: Boolean, modifier: Modifier = Modifier) {
    var measured by remember(url) { mutableStateOf(PictureRatios.of(url)) }
    val onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = if (natural) {
        { success ->
            val size = success.painter.intrinsicSize
            if (size.isSpecified && size.height > 0f) {
                PictureRatios.put(url, size.width / size.height)
                measured = size.width / size.height
            }
        }
    } else {
        null
    }
    HejtoPicture(
        model = url,
        contentDescription = stringResource(R.string.ds_post_image),
        contentScale = ContentScale.Crop,
        onSuccess = onSuccess,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(HejtoCardMetrics.pictureRatio(measured.takeIf { natural }))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

@Composable
fun HejtoMaskedPanel(reason: String, onReveal: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
            Text(text = reason, style = MaterialTheme.typography.titleSmall)
            Text(
                text = stringResource(R.string.ds_masked_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            val revealDescription = stringResource(R.string.ds_reveal_described, reason)
            FilledTonalButton(
                onClick = onReveal,
                modifier = Modifier
                    .heightIn(min = MinTouchTarget)
                    .semantics { contentDescription = revealDescription },
            ) {
                Text(stringResource(R.string.ds_reveal))
            }
        }
    }
}

@Composable
private fun LinkHostRow(host: String) {
    val description = stringResource(R.string.ds_link_host, host)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.m)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        Icon(
            imageVector = HejtoIcons.Link,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(HejtoCardMetrics.linkIcon),
        )
        Text(
            text = host,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
internal fun PriceRow(price: PostPriceUi, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        price.sale?.let { sale ->
            Text(
                text = sale,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        price.regular?.let { regular ->
            val was = stringResource(R.string.ds_price_was, regular)
            Text(
                text = regular,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textDecoration = TextDecoration.LineThrough,
                modifier = Modifier.clearAndSetSemantics { contentDescription = was },
            )
        }
        price.coupon?.let { coupon ->
            val spoken = stringResource(R.string.ds_coupon_code_a11y, coupon)
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
            ) {
                Text(
                    text = stringResource(R.string.ds_coupon_code, coupon),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s),
                )
            }
        }
    }
}
