package pl.hejtownik.core.repo

enum class ProfileOrder(internal val orderDir: String) {
    Newest("desc"),
    Oldest("asc"),
}

enum class ProfilePosts {

    Added,

    Commented,

    Liked,
    ;

    fun query(username: String, order: ProfileOrder, page: Int, pageSize: Int): FeedQuery {
        val name = cleanUsername(username)
        return FeedQuery(
            page = page,
            pageSize = pageSize,
            oldestFirst = order == ProfileOrder.Oldest,
            users = if (this == Added) listOf(name) else emptyList(),
            commentedBy = name.takeIf { this == Commented },
            likedBy = name.takeIf { this == Liked },
        )
    }
}

object ProfileContent {

    const val MAX_COMMENTS_PAGE_SIZE: Int = 50
}
