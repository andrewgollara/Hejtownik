package pl.hejtownik.android.nav

sealed interface ReactionTarget {
    val slug: String

    data class Post(override val slug: String) : ReactionTarget

    data class Comment(override val slug: String, val commentId: String) : ReactionTarget
}
