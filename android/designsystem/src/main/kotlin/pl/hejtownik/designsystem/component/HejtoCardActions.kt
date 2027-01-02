@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.text.pillCount
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.MinTouchTarget
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun pillVerticalPadding() = if (LocalHejtoLook.current.compactBars) HejtoSpacing.xs else HejtoSpacing.s

private const val DisabledAlpha = 0.38f
private const val FullTurnDegrees = 360f

@Composable
internal fun HejtoCardActionRow(
    post: PostCardUi,
    onLikeToggle: (Boolean) -> Unit,
    onCommentsClick: () -> Unit,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null,
    onFavoriteToggle: ((Boolean) -> Unit)? = null,
    onFollowToggle: ((Boolean) -> Unit)? = null,
    likeHaptics: Boolean = true,
    onShowReactions: (() -> Unit)? = null,
    onSummon: (() -> Unit)? = null,
    onHide: (() -> Unit)? = null,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            LikePill(liked = post.liked, count = post.likeCount, onToggle = onLikeToggle, enabled = post.likesEnabled, haptics = likeHaptics, locked = post.likeLocked && post.liked, onShowReactions = onShowReactions)
            CommentPill(count = post.commentCount, onClick = onCommentsClick)
            if (post.hot) HotMarker()
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onShare != null) {
                IconButton(onClick = onShare, modifier = Modifier.size(MinTouchTarget)) {
                    Icon(
                        imageVector = HejtoIcons.Share,
                        contentDescription = stringResource(R.string.ds_share),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(HejtoCardMetrics.icon),
                    )
                }
            }
            HejtoPostMoreMenu(
                favorited = post.favorited,
                followed = post.followed,
                onFavoriteToggle = onFavoriteToggle,
                onFollowToggle = onFollowToggle,
                favoritesEnabled = post.favoritesEnabled,
                onSummon = onSummon,
                onHide = onHide,
                buttonLabel = stringResource(if (onSummon != null || onHide != null) R.string.ds_more_options else R.string.ds_more_save_follow),
            )
        }
    }
}

@Composable
internal fun LikePill(
    liked: Boolean,
    count: Int,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    haptics: Boolean = true,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    onShowReactions: (() -> Unit)? = null,
    locked: Boolean = false,
) {
    val feedback = LocalHapticFeedback.current
    val reducedMotion = LocalReducedMotion.current
    val showCounters = LocalHejtoLook.current.showCounters
    val accent = HejtoTheme.accent
    val scheme = MaterialTheme.colorScheme
    val scale = remember { Animatable(1f) }
    val burst = remember { Animatable(0f) }
    val springSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    var lastLiked by remember { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        if (liked != lastLiked) {
            lastLiked = liked
            if (reducedMotion) {
                scale.snapTo(1f)
                burst.snapTo(0f)
            } else {
                scale.snapTo(if (liked) 0.55f else 0.85f)
                if (liked) {
                    launch {
                        burst.snapTo(0f)
                        burst.animateTo(1f, tween(HejtoCardMetrics.BurstMillis, easing = LinearOutSlowInEasing))
                    }
                }
                scale.animateTo(1f, springSpec)
            }
        }
    }


    val action = stringResource(if (locked) R.string.ds_like_given else if (liked) R.string.ds_unlike else R.string.ds_like)
    val countLabel = polishPluralString(count, R.string.ds_likes_one, R.string.ds_likes_few, R.string.ds_likes_many)
    val disabledReason = stringResource(R.string.ds_likes_disabled)
    val whoReacted = stringResource(R.string.ds_who_reacted)
    val showReactions = if (enabled) onShowReactions else null
    val state = if (!enabled) {
        if (showCounters) "$disabledReason, $countLabel" else disabledReason
    } else if (showCounters) {
        stringResource(if (liked) R.string.ds_like_state_liked else R.string.ds_like_state_not_liked, countLabel)
    } else {
        stringResource(if (liked) R.string.ds_like_state_liked_plain else R.string.ds_like_state_not_liked_plain)
    }

    val filled = liked && enabled
    val colorSpec = if (reducedMotion) snap<Color>() else MaterialTheme.motionScheme.defaultEffectsSpec<Color>()
    val container by animateColorAsState(if (filled) accent.accent else container, colorSpec, label = "likePillContainer")
    val content = when {
        !enabled -> scheme.onSurface.copy(alpha = DisabledAlpha)
        liked -> accent.onAccent
        else -> scheme.onSurfaceVariant
    }
    val burstShape = MaterialShapes.Cookie4Sided.toShape()
    val burstInk = accent.onAccent

    Box(
        modifier = modifier
            .heightIn(min = MinTouchTarget)
            .widthIn(min = MinTouchTarget)
            .clip(CircleShape)
            .semantics {
                contentDescription = action
                stateDescription = state
                toggleableState = ToggleableState(liked)
                if (locked) disabled()
            }


            .combinedClickable(
                enabled = enabled,
                role = Role.Checkbox,
                onLongClickLabel = if (showReactions != null) whoReacted else null,
                onLongClick = showReactions,
                onClick = onClick@{
                    if (locked) return@onClick
                    val nowLiked = !liked

                    if (haptics) feedback.performHapticFeedback(if (nowLiked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
                    onToggle(nowLiked)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(container)
                .padding(horizontal = HejtoSpacing.m, vertical = pillVerticalPadding()),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (liked) HejtoIcons.Bolt else HejtoIcons.BoltOutline,
                contentDescription = null,
                tint = content,
                modifier = Modifier
                    .size(HejtoCardMetrics.icon)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
            )
            if (locked) {

                Spacer(Modifier.size(HejtoSpacing.xs))
                Text(text = action, style = MaterialTheme.typography.labelLarge, color = content, modifier = Modifier.clearAndSetSemantics { })
            }
            if (showCounters) {
                AnimatedContent(
                    targetState = count,
                    transitionSpec = {
                        if (reducedMotion) {
                            EnterTransition.None togetherWith ExitTransition.None using SizeTransform(clip = false) { _, _ -> snap() }
                        } else {
                            val up = targetState > initialState
                            (slideInVertically { if (up) it else -it } + fadeIn()) togetherWith
                                (slideOutVertically { if (up) -it else it } + fadeOut()) using
                                SizeTransform(clip = false)
                        }
                    },
                    label = "likeCount",
                    modifier = Modifier.clearAndSetSemantics { },
                ) { value ->

                    pillCount(value, showCounters = true)?.let { text ->
                        Row {
                            Spacer(Modifier.size(HejtoSpacing.xs))
                            Text(text = text, style = MaterialTheme.typography.labelLarge, color = content)
                        }
                    }
                }
            }
        }

        Spacer(
            Modifier.matchParentSize().drawBehind {
                val progress = burst.value
                if (progress <= 0f || progress >= 1f) return@drawBehind
                val heart = HejtoCardMetrics.icon.toPx()
                val startX = HejtoSpacing.m.toPx() + heart / 2f
                val cx = if (layoutDirection == LayoutDirection.Rtl) size.width - startX else startX
                val cy = size.height / 2f
                val tiny = heart / 4f * (1f - 0.4f * progress)

                val radius = heart * (0.4f + 0.35f * progress)
                val path = (burstShape.createOutline(Size(tiny, tiny), layoutDirection, this) as? Outline.Generic)?.path ?: return@drawBehind
                for (i in 0 until HejtoCardMetrics.BurstShapes) {
                    val angle = Math.toRadians((FullTurnDegrees / HejtoCardMetrics.BurstShapes * i).toDouble())
                    translate(cx + radius * cos(angle).toFloat() - tiny / 2f, cy + radius * sin(angle).toFloat() - tiny / 2f) {
                        drawPath(path, color = burstInk, alpha = 1f - progress)
                    }
                }
            },
        )
    }
}

@Composable
internal fun CommentPill(
    count: Int,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    val showCounters = LocalHejtoLook.current.showCounters
    val spoken = if (showCounters) {
        polishPluralString(count, R.string.ds_comments_one, R.string.ds_comments_few, R.string.ds_comments_many)
    } else {
        stringResource(R.string.ds_comments_plain)
    }
    val openComments = stringResource(R.string.ds_open_comments)
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = modifier
            .heightIn(min = MinTouchTarget)
            .widthIn(min = MinTouchTarget)
            .clip(CircleShape)

            .then(if (onClick != null) Modifier.clickable(onClickLabel = openComments, role = Role.Button, onClick = onClick) else Modifier)
            .semantics { contentDescription = spoken },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(container)
                .padding(horizontal = HejtoSpacing.m, vertical = pillVerticalPadding())
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = HejtoIcons.Comment, contentDescription = null, tint = ink, modifier = Modifier.size(HejtoCardMetrics.icon))
            pillCount(count, showCounters)?.let { text ->
                Spacer(Modifier.size(HejtoSpacing.xs))
                Text(text = text, style = MaterialTheme.typography.labelLarge, color = ink)
            }
        }
    }
}

@Composable
internal fun HotMarker(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.ds_hot_post)
    val accent = HejtoTheme.accent
    Box(
        modifier = modifier
            .size(HejtoCardMetrics.hotBadge)
            .clip(CircleShape)
            .background(accent.accent)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Image
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(imageVector = HejtoIcons.Flame, contentDescription = null, tint = accent.onAccent, modifier = Modifier.size(HejtoCardMetrics.hotIcon))
    }
}
