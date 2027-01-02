package pl.hejtownik.android.feed

import pl.hejtownik.android.interact.PostFlags
import pl.hejtownik.android.interact.withFlags
import pl.hejtownik.android.mute.MuteMatch
import pl.hejtownik.core.model.Post
import pl.hejtownik.designsystem.component.PostCardUi

data class FeedItem(val slug: String, val card: PostCardUi, val post: Post, val mutedBy: MuteMatch? = null)

internal fun FeedItem.withFlags(flags: PostFlags): FeedItem {
    val updated = post.withFlags(flags)
    if (updated === post) return this
    return copy(
        card = card.copy(
            liked = flags.liked,
            likeCount = flags.likeCount,
            favorited = flags.favorited,
            followed = flags.followed,
            commentCount = flags.commentCount,
        ),
        post = updated,
    )
}
