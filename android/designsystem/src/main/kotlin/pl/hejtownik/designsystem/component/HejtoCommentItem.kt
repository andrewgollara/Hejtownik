package pl.hejtownik.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.markdown.HejtoLink
import pl.hejtownik.designsystem.markdown.HejtoMarkdown
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.LocalHejtoLook
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val RailStep = 16.dp

private val RailWidth = 2.dp

private const val HighlightFadeMillis = 400

const val JumpToParentMinDepth = 2

private const val RailAlpha = 0.55f

private const val CommentImageAspectRatio = 4f / 3f

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HejtoCommentItem(
    row: CommentRowUi,
    onLikeToggle: (commentId: String, wantsLiked: Boolean) -> Unit,
    onToggleCollapse: (commentId: String) -> Unit,
    onLinkClick: (HejtoLink) -> Unit,
    modifier: Modifier = Modifier,
    onImageClick: ((url: String) -> Unit)? = null,
    onImageLongClick: ((url: String) -> Unit)? = null,
    onReply: ((commentId: String, authorName: String) -> Unit)? = null,
    highlighted: Boolean = false,
    onReport: ((commentId: String) -> Unit)? = null,
    onModerate: ((commentId: String) -> Unit)? = null,

    onEdit: ((commentId: String) -> Unit)? = null,
    onDelete: ((commentId: String) -> Unit)? = null,
    likeHaptics: Boolean = true,

    onShowReactions: ((commentId: String) -> Unit)? = null,

    onAuthorClick: ((authorName: String) -> Unit)? = null,

    onSummon: (() -> Unit)? = null,

    mediaContent: (@Composable (media: MediaUi, number: Int?) -> Unit)? = null,

    authorBadge: String? = null,

    onJumpToParent: ((parentId: String) -> Unit)? = null,

    onQuote: ((commentId: String, authorName: String, text: String) -> Unit)? = null,

    onClick: (() -> Unit)? = null,
) {
    val comment = row.comment
    val tint = MaterialTheme.colorScheme.secondaryContainer
    val highlight by animateColorAsState(
        targetValue = if (highlighted) tint else tint.copy(alpha = 0f),
        animationSpec = if (LocalReducedMotion.current) snap() else tween(durationMillis = HighlightFadeMillis),
        label = "comment highlight",
    )
    val feedback = LocalHapticFeedback.current

    val doubleTapLike = LocalHejtoLook.current.doubleTapLike && comment.likesEnabled && !comment.liked

    val showReactions: (() -> Unit)? = if (onShowReactions != null && comment.likesEnabled && comment.deletedNotice == null && comment.moderationNote == null) ({ onShowReactions(comment.id) }) else null
    val currentShow by rememberUpdatedState(showReactions)
    val currentLikeToggle by rememberUpdatedState(onLikeToggle)
    val currentClick by rememberUpdatedState(onClick)
    val railColor = MaterialTheme.colorScheme.outline.copy(alpha = RailAlpha)
    val railStep = RailStep
    val railCount = row.railOwners.size

    val selectable = remember { SelectableTextRegion() }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(highlight)
            .onPlaced { selectable.row = it }
            .then(
                if (doubleTapLike || showReactions != null || onClick != null) {

                    Modifier.pointerInput(comment.id, doubleTapLike, showReactions != null, onClick != null, onQuote != null) {
                        detectTapGestures(
                            onTap = if (onClick != null) ({ _: androidx.compose.ui.geometry.Offset -> currentClick?.invoke() }) else null,
                            onDoubleTap = if (doubleTapLike) {
                                {
                                    if (likeHaptics) feedback.performHapticFeedback(HapticFeedbackType.ToggleOn)
                                    currentLikeToggle(comment.id, true)
                                }
                            } else {
                                null
                            },

                            onLongPress = if (showReactions != null) ({ at: androidx.compose.ui.geometry.Offset -> if (onQuote == null || !selectable.covers(at)) currentShow?.invoke() }) else null,
                        )
                    }
                } else {
                    Modifier
                },
            )
            .drawBehind {
                val rtl = layoutDirection == LayoutDirection.Rtl
                repeat(railCount) { level ->
                    val fromStart = (level * railStep.toPx()) + railStep.toPx() / 2f
                    val x = if (rtl) size.width - fromStart else fromStart
                    drawLine(railColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = RailWidth.toPx())
                }
            },
    ) {
        if (railCount > 0) {

            Row(Modifier.matchParentSize()) {
                row.railOwners.forEach { owner ->

                    Box(
                        Modifier
                            .width(railStep)
                            .fillMaxHeight()
                            .pointerInput(owner) { detectTapGestures { onToggleCollapse(owner) } },
                    )
                }
            }
        }
        Column(
            modifier = Modifier.padding(start = railStep * railCount + HejtoSpacing.xs, end = HejtoSpacing.xs, top = HejtoSpacing.s, bottom = HejtoSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs),
        ) {
            CommentHeader(row = row, onToggleCollapse = onToggleCollapse, highlighted = highlighted, authorBadge = authorBadge, onReport = onReport, onModerate = onModerate, onEdit = onEdit, onDelete = onDelete, onSummon = onSummon, onAuthorClick = onAuthorClick)
            if (onJumpToParent != null && row.parentId != null && comment.depth >= JumpToParentMinDepth) {
                JumpToParent(parentId = row.parentId, parentAuthor = row.parentAuthor.orEmpty(), onJump = onJumpToParent)
            }
            HejtoModerationMarks(note = comment.moderationNote, deleted = comment.deletedNotice)
            if (comment.contentMarkdown.isNotBlank()) {
                Box(Modifier.onPlaced { selectable.text = it }) {
                    HejtoQuotableSelection(onQuote = onQuote?.let { quote -> { text -> quote(comment.id, comment.authorName, text) } }, wholeMarkdown = comment.contentMarkdown) {
                        HejtoMarkdown(
                            content = comment.contentMarkdown,
                            onLinkClick = onLinkClick,
                            modifier = Modifier.fillMaxWidth().padding(end = HejtoSpacing.s),
                        )
                    }
                }
            }
            for (url in comment.imageUrls) {
                val zoom = stringResource(R.string.ds_zoom_image)
                val saveLabel = stringResource(R.string.ds_save_media)
                AsyncImage(
                    model = url,
                    contentDescription = stringResource(R.string.ds_comment_image),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .padding(end = HejtoSpacing.s)
                        .fillMaxWidth()
                        .aspectRatio(CommentImageAspectRatio)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .then(
                            if (onImageClick != null) {
                                Modifier.combinedClickable(
                                    onClickLabel = zoom,
                                    role = Role.Button,
                                    onLongClickLabel = if (onImageLongClick != null) saveLabel else null,
                                    onLongClick = onImageLongClick?.let { { it(url) } },
                                    onClick = { onImageClick(url) },
                                )
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            if (mediaContent != null) {
                comment.media.forEachIndexed { index, media ->

                    key(media.key) { Box(Modifier.padding(end = HejtoSpacing.s)) { mediaContent(media, if (comment.media.size > 1) index + 1 else null) } }
                }
            }
            CommentFooter(row = row, onLikeToggle = onLikeToggle, onToggleCollapse = onToggleCollapse, onReply = onReply, likeHaptics = likeHaptics, onShowReactions = showReactions)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentHeader(row: CommentRowUi, onToggleCollapse: (String) -> Unit, highlighted: Boolean, authorBadge: String?, onReport: ((String) -> Unit)?, onModerate: ((String) -> Unit)?, onEdit: ((String) -> Unit)?, onDelete: ((String) -> Unit)?, onSummon: (() -> Unit)?, onAuthorClick: ((String) -> Unit)?) {
    val comment = row.comment
    val openProfile = stringResource(R.string.ds_open_author_profile)

    val toProfile = if (onAuthorClick != null) Modifier.clickable(onClickLabel = openProfile, role = Role.Button) { onAuthorClick(comment.authorName) } else Modifier
    val fromNotification = stringResource(R.string.ds_comment_from_notification)

    val depthDescription = if (comment.depth > 0) stringResource(R.string.ds_reply_depth, comment.depth) else null
    val floor = MaterialTheme.colorScheme.background
    val rank = comment.authorRank?.takeIf { LocalHejtoLook.current.showRankBadges }
    val rgb = comment.authorRankColorRgb.takeIf { rank != null }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {

        RankRingAvatar(
            imageUrl = comment.authorAvatarUrl,
            name = comment.authorName,
            ringColor = rgb?.let { rankColorOn(it, floor, RankRingMinContrast) },
            size = if (comment.depth > 0) HejtoCardMetrics.replyAvatar else HejtoCardMetrics.commentAvatar,
            modifier = if (onAuthorClick != null) toProfile.semantics { contentDescription = "$openProfile: ${comment.authorName}" } else toProfile,
        )

        FlowRow(
            modifier = Modifier.weight(1f),
            itemVerticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            HejtoAuthorName(
                name = comment.authorName,
                sponsor = comment.authorSponsor,
                exSponsor = comment.authorExSponsor,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                modifier = toProfile,
            )
            if (authorBadge != null) AuthorBadge(authorBadge)
            if (rank != null) {
                val spoken = stringResource(R.string.ds_rank_description, rank)
                Text(
                    text = rank,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (rgb != null) rankColorOn(rgb, floor, RankTextMinContrast) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
                )
            }
            Text(
                text = comment.timeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                modifier = if (highlighted || depthDescription != null) {
                    Modifier.semantics { stateDescription = listOfNotNull(depthDescription, fromNotification.takeIf { highlighted }).joinToString(", ") }
                } else {
                    Modifier
                },
            )
        }
        if (row.hasReplies) {
            val label = stringResource(if (row.collapsed) R.string.ds_expand_replies_count else R.string.ds_collapse_replies_count, comment.replyCount)
            IconButton(onClick = { onToggleCollapse(comment.id) }, modifier = Modifier.semantics { contentDescription = label }) {
                Icon(
                    imageVector = if (row.collapsed) HejtoIcons.ExpandMore else HejtoIcons.ExpandLess,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (onReport != null || onModerate != null || onEdit != null || onDelete != null || onSummon != null) {
            CommentMoreMenu(
                onReport = onReport?.let { r -> { r(comment.id) } },
                onModerate = onModerate?.let { m -> { m(comment.id) } },
                onEdit = onEdit?.let { e -> { e(comment.id) } },
                onDelete = onDelete?.let { d -> { d(comment.id) } },
                onSummon = onSummon,
            )
        }
    }
}

@Composable
private fun AuthorBadge(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        maxLines = 1,
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .padding(horizontal = HejtoSpacing.s, vertical = 2.dp),
    )
}

@Composable
private fun JumpToParent(parentId: String, parentAuthor: String, onJump: (String) -> Unit) {
    val label = stringResource(R.string.ds_jump_to_parent, parentAuthor)
    TextButton(
        onClick = { onJump(parentId) },
        modifier = Modifier.heightIn(min = MinTouchTarget),
    ) {
        Icon(imageVector = HejtoIcons.ExpandLess, contentDescription = null, modifier = Modifier.size(HejtoCardMetrics.linkIcon))
        Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = HejtoSpacing.xs))
    }
}

@Composable
private fun CommentMoreMenu(onReport: (() -> Unit)?, onModerate: (() -> Unit)?, onEdit: (() -> Unit)?, onDelete: (() -> Unit)?, onSummon: (() -> Unit)?) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(
                imageVector = HejtoIcons.More,
                contentDescription = stringResource(R.string.ds_comment_more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (onEdit != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_edit_comment)) },
                    onClick = {
                        expanded = false
                        onEdit()
                    },
                )
            }
            if (onDelete != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_delete_comment), color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        expanded = false
                        onDelete()
                    },
                )
            }
            if (onSummon != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_summon)) },
                    onClick = {
                        expanded = false
                        onSummon()
                    },
                )
            }
            if (onReport != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_report_comment)) },
                    onClick = {
                        expanded = false
                        onReport()
                    },
                )
            }
            if (onModerate != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.ds_moderate_comment)) },
                    onClick = {
                        expanded = false
                        onModerate()
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentFooter(
    row: CommentRowUi,
    onLikeToggle: (String, Boolean) -> Unit,
    onToggleCollapse: (String) -> Unit,
    onReply: ((commentId: String, authorName: String) -> Unit)?,
    likeHaptics: Boolean,
    onShowReactions: (() -> Unit)?,
) {
    val comment = row.comment
    val showCounters = LocalHejtoLook.current.showCounters

    val tonal = MaterialTheme.colorScheme.surfaceContainerHighest

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
    ) {
        LikePill(
            liked = comment.liked,
            count = comment.likeCount,
            onToggle = { wantsLiked -> onLikeToggle(comment.id, wantsLiked) },
            enabled = comment.likesEnabled,
            haptics = likeHaptics,
            container = tonal,
            onShowReactions = onShowReactions,
        )
        if (onReply != null) {

            val replyDescription = stringResource(R.string.ds_reply_to, comment.authorName)
            ReplyPill(onClick = { onReply(comment.id, comment.authorName) }, description = replyDescription, container = tonal)
        }
        when {
            row.collapsed -> TextButton(
                onClick = { onToggleCollapse(comment.id) },
                modifier = Modifier.heightIn(min = MinTouchTarget),
            ) {
                Text(
                    if (showCounters) {
                        polishPluralString(
                            row.hiddenReplyCount,
                            R.string.ds_show_replies_one,
                            R.string.ds_show_replies_few,
                            R.string.ds_show_replies_many,
                        )
                    } else {

                        stringResource(R.string.ds_show_replies_plain)
                    },
                )
            }
            row.hasReplies -> Text(
                text = if (showCounters) {
                    polishPluralString(comment.replyCount, R.string.ds_replies_one, R.string.ds_replies_few, R.string.ds_replies_many)
                } else {
                    stringResource(R.string.ds_replies_plain)
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HejtoSpacing.s),
            )
        }
        if (comment.onlyInApp) {
            Text(
                text = stringResource(R.string.ds_only_in_app),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = HejtoSpacing.s),
            )
        }
    }
}

@Composable
private fun ReplyPill(onClick: () -> Unit, description: String, container: Color) {
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .heightIn(min = MinTouchTarget)
            .widthIn(min = MinTouchTarget)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(container)
                .padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s)
                .clearAndSetSemantics { },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Icon(imageVector = HejtoIcons.Reply, contentDescription = null, tint = ink, modifier = Modifier.size(HejtoCardMetrics.icon))
            Text(text = stringResource(R.string.ds_reply), style = MaterialTheme.typography.labelLarge, color = ink)
        }
    }
}

@Composable
fun HejtoCommentThread(
    roots: List<CommentUi>,
    collapsed: Set<String>,
    onToggleCollapse: (commentId: String) -> Unit,
    onLikeToggle: (commentId: String, wantsLiked: Boolean) -> Unit,
    onLinkClick: (HejtoLink) -> Unit,
    modifier: Modifier = Modifier,
    onReply: ((commentId: String, authorName: String) -> Unit)? = null,
) {
    Column(modifier) {
        for (row in flattenComments(roots, collapsed)) {
            HejtoCommentItem(
                row = row,
                onLikeToggle = onLikeToggle,
                onToggleCollapse = onToggleCollapse,
                onLinkClick = onLinkClick,
                onReply = onReply,
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoCommentThreadPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoCommentThread(
                roots = sampleComments,
                collapsed = emptySet(),
                onToggleCollapse = {},
                onLikeToggle = { _, _ -> },
                onLinkClick = {},
                modifier = Modifier.padding(horizontal = HejtoSpacing.m),
                onReply = { _, _ -> },
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoCommentThreadCollapsedPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoCommentThread(
                roots = sampleComments,
                collapsed = setOf(sampleComments.first().id, sampleComments.first().replies.first().replies.first().id),
                onToggleCollapse = {},
                onLikeToggle = { _, _ -> },
                onLinkClick = {},
                modifier = Modifier.padding(horizontal = HejtoSpacing.m),
            )
        }
    }
}

private class SelectableTextRegion {
    var row: LayoutCoordinates? = null
    var text: LayoutCoordinates? = null

    fun covers(at: Offset): Boolean {
        val row = row?.takeIf { it.isAttached } ?: return false
        val text = text?.takeIf { it.isAttached } ?: return false
        return row.localBoundingBoxOf(text).contains(at)
    }
}
