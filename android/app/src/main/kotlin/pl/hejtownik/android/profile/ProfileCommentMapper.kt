package pl.hejtownik.android.profile

import pl.hejtownik.android.detail.toCommentTree
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.core.model.Comment
import pl.hejtownik.designsystem.text.cleanExcerpt
import java.time.ZoneId
import kotlin.time.Instant

private const val POST_LABEL_MAX_CHARS = 200

fun Comment.toProfileComment(now: Instant, zone: ZoneId, strings: RelativeTimeStrings): ProfileCommentUi? {
    if (isDeleted) return null
    val slug = (post?.slug ?: postSlug)?.takeIf { it.isNotBlank() } ?: return null
    val ui = listOf(copy(replies = emptyList())).toCommentTree(now, zone, strings, seen = HashSet()).firstOrNull() ?: return null
    val label = cleanExcerpt((post?.excerpt?.takeIf { it.isNotBlank() } ?: post?.title).orEmpty()).take(POST_LABEL_MAX_CHARS)
    return ProfileCommentUi(comment = ui, postSlug = slug, postLabel = label, createdAt = createdAt)
}
