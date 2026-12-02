package pl.hejtownik.android.interact

import pl.hejtownik.core.model.Post

data class PostFlags(
    val liked: Boolean,
    val likeCount: Int,
    val favorited: Boolean,
    val followed: Boolean,
    val commentCount: Int,
    val likesEnabled: Boolean = true,
    val commentsEnabled: Boolean = true,
    val favoritesEnabled: Boolean = true,
)

internal fun Post.flags(): PostFlags = PostFlags(
    liked = isLiked,
    likeCount = numLikes,
    favorited = isFavorited,
    followed = isFollowed,
    commentCount = numComments,
    likesEnabled = likesEnabled,
    commentsEnabled = commentsEnabled,
    favoritesEnabled = favoritesEnabled,
)

internal fun Post.withFlags(flags: PostFlags): Post {
    if (isLiked == flags.liked && numLikes == flags.likeCount && isFavorited == flags.favorited &&
        isFollowed == flags.followed && numComments == flags.commentCount
    ) {
        return this
    }
    return copy(
        isLiked = flags.liked,
        numLikes = flags.likeCount,
        isFavorited = flags.favorited,
        isFollowed = flags.followed,
        numComments = flags.commentCount,
    )
}
