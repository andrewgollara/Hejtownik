package pl.hejtownik.android.detail

import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.moderation.ModerationLabels
import pl.hejtownik.android.moderation.deletedBanner
import pl.hejtownik.android.moderation.moderationBadge
import pl.hejtownik.android.feed.formatRelativeTime
import pl.hejtownik.android.feed.httpsOrNull
import pl.hejtownik.android.media.commentEmbedsOf
import pl.hejtownik.android.profile.RANK_MAX_CHARS
import pl.hejtownik.android.profile.parseRgbHex
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.SITE_COMMENT_DEPTH
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.MaxCommentDepth
import pl.hejtownik.designsystem.text.cleanExcerpt
import java.time.ZoneId
import kotlin.time.Instant

private const val AVATAR_MIN_WIDTH = 128

private const val IMAGE_MIN_WIDTH = 720

fun List<Comment>.toCommentTree(
    now: Instant,
    zone: ZoneId,
    strings: RelativeTimeStrings,
    seen: MutableSet<String>,
    showRanks: Boolean = true,
    moderation: ModerationLabels? = null,
): List<CommentUi> = CommentTreeBuilder(now, zone, strings, seen, showRanks, moderation).build(this, depth = 0)

private class CommentTreeBuilder(
    private val now: Instant,
    private val zone: ZoneId,
    private val strings: RelativeTimeStrings,
    private val seen: MutableSet<String>,
    private val showRanks: Boolean,
    private val moderation: ModerationLabels?,
) {
    fun build(comments: List<Comment>, depth: Int): List<CommentUi> {
        val result = ArrayList<CommentUi>(comments.size)
        for (comment in comments) {
            if (!seen.add(comment.uuid)) continue
            if (depth < MaxCommentDepth) {
                val replies = build(comment.replies, depth + 1)
                result += comment.toUi(depth, replies, replyCount = replies.sumOf { it.replyCount + 1 })
            } else {

                result += comment.toUi(depth, emptyList(), replyCount = 0)
                appendDescendants(comment, result)
            }
        }
        return result
    }

    private fun appendDescendants(root: Comment, into: MutableList<CommentUi>) {
        val pending = ArrayList<Comment>()
        for (index in root.replies.indices.reversed()) pending += root.replies[index]
        while (pending.isNotEmpty()) {
            val comment = pending.removeAt(pending.lastIndex)
            if (!seen.add(comment.uuid)) continue
            into += comment.toUi(MaxCommentDepth, emptyList(), replyCount = 0)
            for (index in comment.replies.indices.reversed()) pending += comment.replies[index]
        }
    }

    private fun Comment.toUi(depth: Int, replies: List<CommentUi>, replyCount: Int): CommentUi {

        val rank = if (showRanks) author.rank?.trim()?.takeIf { it.isNotEmpty() }?.take(RANK_MAX_CHARS) else null
        val text = cleanExcerpt(content)
        val deleted = deletedBanner(moderation)
        return CommentUi(
            id = uuid,
            authorName = author.username,
            authorAvatarUrl = author.avatar?.bestFor(AVATAR_MIN_WIDTH)?.httpsOrNull(),
            authorSponsor = author.sponsor,
            authorExSponsor = author.exSponsor,
            authorRank = rank,
            authorRankColorRgb = parseRgbHex(author.rankColor).takeIf { rank != null },
            timeLabel = formatRelativeTime(createdAt, now, zone, strings),
            contentMarkdown = text,
            likeCount = numLikes,
            liked = isLiked,
            depth = depth,
            replies = replies,
            replyCount = replyCount,
            imageUrls = images.pictureUrls(),
            likesEnabled = likesEnabled,
            moderationNote = moderationBadge(moderation),
            deletedNotice = deleted,

            media = if (deleted != null || isDeleted) emptyList() else commentEmbedsOf(text),
            onlyInApp = depth > SITE_COMMENT_DEPTH,
        )
    }
}

internal fun List<ImageRef>.pictureUrls(): List<String> = mapNotNull { image ->
    if (image.type.equals("video", ignoreCase = true)) null else image.bestFor(IMAGE_MIN_WIDTH)?.httpsOrNull()
}
