package pl.hejtownik.core.livewatch.source

import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.Report
import pl.hejtownik.core.model.ReportAction
import pl.hejtownik.core.model.ReportSource
import kotlin.time.Instant

private fun String?.bounded(max: Int): String? = LiveClip.line(this, max).takeIf { it.isNotEmpty() }

internal fun Post.liveKey(): String? = LiveClip.id(uuid)?.takeIf { LiveClip.targetFits(slug) }?.let { "post:$it" }

internal fun Comment.liveKey(): String? = LiveClip.id(uuid)?.takeIf { LiveClip.targetFits(postSlug) && LiveClip.targetFits(post?.slug) }?.let { "comment:$it" }

internal fun Report.liveKey(): String? = LiveClip.id(uuid)?.takeIf { LiveClip.targetFits(identifier, LiveClip.MAX_IDENTIFIER) }?.let { "report:$it" }

internal fun Report.decisionKey(): String? = LiveClip.id(uuid)?.let { "decision:$it" }

internal fun Post.toLive(now: Instant): LivePost = LivePost(
    uuid = LiveClip.id(uuid).orEmpty(),
    slug = LiveClip.line(slug, LiveClip.MAX_ID),
    at = createdAt.clampedTo(now),
    author = LiveClip.line(author.username, LiveClip.MAX_NAME),
    title = LiveClip.line(title, LiveClip.MAX_TITLE),
    excerpt = LiveClip.line(excerpt.ifEmpty { contentPlain }, LiveClip.MAX_EXCERPT),
    community = community?.slug.bounded(LiveClip.MAX_ID),
    tags = tags.asSequence().mapNotNull { it.name.bounded(LiveClip.MAX_NAME) }.take(LiveClip.MAX_TAGS).toList(),
    flags = LiveFlags(
        explicitLanguage = explicitLanguage,
        nsfw = nsfw,
        controversial = controversial,
        warContent = warContent,
        deleted = isDeleted,
        pendingReports = pendingReports?.pendingCount ?: 0,
        automoderator = pendingReports?.automoderator == true,
    ),
)

internal fun Post.scanText(): ScanText = ScanText(
    title = LiveClip.raw(title),
    body = LiveClip.raw(contentPlain.ifEmpty { content }),
)

internal fun Comment.toLive(now: Instant): LiveComment = LiveComment(
    uuid = LiveClip.id(uuid).orEmpty(),
    postSlug = (postSlug ?: post?.slug).bounded(LiveClip.MAX_ID),
    at = createdAt.clampedTo(now),
    author = LiveClip.line(author.username, LiveClip.MAX_NAME),
    postTitle = post?.title.bounded(LiveClip.MAX_TITLE),
    excerpt = LiveClip.line(contentPlain.ifEmpty { content }, LiveClip.MAX_EXCERPT),
    flags = LiveFlags(
        explicitLanguage = explicitLanguage,
        deleted = isDeleted,
        pendingReports = pendingReports?.pendingCount ?: numReports?.coerceAtLeast(0) ?: 0,
        automoderator = pendingReports?.automoderator == true,
    ),
)

internal fun Comment.scanText(): ScanText = ScanText(title = "", body = LiveClip.raw(contentPlain.ifEmpty { content }))

internal fun Report.toLiveReport(now: Instant): LiveReport = LiveReport(
    uuid = LiveClip.id(uuid).orEmpty(),
    at = createdAt?.clampedTo(now),
    targetType = type.bounded(LiveClip.MAX_TYPE),
    identifier = identifier.bounded(LiveClip.MAX_IDENTIFIER),
    reason = reason.bounded(LiveClip.MAX_REASON),
    fromAutomoderator = reportSource == ReportSource.Automoderator,
    botDecision = suggestion?.takeIf { it.isUsable }?.decision.bounded(LiveClip.MAX_NAME),
    botConfidence = suggestion?.takeIf { it.isUsable }?.confidencePercent,
    botAgreed = suggestion?.agreed,
)

internal fun Report.toLiveDecision(rejected: Boolean, now: Instant, withModerator: Boolean = false): LiveDecision = LiveDecision(
    uuid = LiveClip.id(uuid).orEmpty(),
    at = (decidedAt ?: actions.firstNotNullOfOrNull { it.createdAt } ?: createdAt)?.clampedTo(now),
    rejected = rejected,
    actions = actions.asSequence().flatMap { it.actions.asSequence() }.mapNotNull { it.bounded(LiveClip.MAX_NAME) }.distinct()
        .take(LiveClip.MAX_ACTIONS).toList(),
    reason = reason.bounded(LiveClip.MAX_REASON),
    reportedAt = createdAt?.clampedTo(now),
    moderator = if (withModerator) decidingAction(rejected)?.author?.username.bounded(LiveClip.MAX_NAME) else null,
)

private fun Report.decidingAction(rejected: Boolean): ReportAction? {
    val kind = if (rejected) "rejected" else "resolved"
    return actions.firstOrNull { it.author != null && it.type.equals(kind, ignoreCase = true) } ?: actions.firstOrNull { it.author != null }
}
