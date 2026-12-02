package pl.hejtownik.android.detail

import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.ImageRef
import pl.hejtownik.core.model.UserSummary
import kotlin.time.Instant

internal fun testComment(
    uuid: String,
    vararg replies: Comment,
    content: String = "Treść $uuid",
    author: String = "kasia",
    rank: String? = null,
    rankColor: String? = null,
    avatar: ImageRef? = null,
    images: List<ImageRef> = emptyList(),
    numLikes: Int = 0,
    isLiked: Boolean = false,
    likesEnabled: Boolean = true,
    createdAt: Instant = Instant.parse("2026-10-04T10:00:00+02:00"),
): Comment = Comment(
    uuid = uuid,
    content = content,
    contentPlain = content,
    images = images,
    author = UserSummary(username = author, avatar = avatar, rank = rank, rankColor = rankColor),
    createdAt = createdAt,
    numLikes = numLikes,
    isLiked = isLiked,
    likesEnabled = likesEnabled,
    replies = replies.toList(),
)

internal fun commentChain(length: Int, prefix: String = "c"): Comment {
    require(length >= 1)
    var chain = testComment("$prefix${length - 1}")
    for (i in length - 2 downTo 0) chain = testComment("$prefix$i", chain)
    return chain
}
