package pl.hejtownik.core.repo

import pl.hejtownik.core.model.PostType

enum class FeedSort(internal val orderBy: String) {
    Newest("p.createdAt"),
    Hot("p.hotness"),
    MostLiked("p.numLikes"),
    MostCommented("p.numComments"),
    Random("rand"),
}

enum class Period(internal val wire: String) {
    Hours3("3h"),
    Hours6("6h"),
    Hours12("12h"),
    Hours24("24h"),
    Week("week"),
    Month("month"),
    All("all"),
}

enum class CommentOrder(internal val orderBy: String, internal val orderDir: String) {
    Oldest("c.createdAt", "asc"),
    Newest("c.createdAt", "desc"),
    MostLiked("c.numLikes", "desc"),
}

data class FeedQuery(
    val sort: FeedSort = FeedSort.Newest,
    val period: Period = Period.All,
    val tags: List<String> = emptyList(),
    val community: String? = null,
    val types: List<PostType> = emptyList(),
    val search: String? = null,
    val page: Int = 1,
    val pageSize: Int = 20,
    val users: List<String> = emptyList(),
    val followed: Boolean = false,
    val favorited: Boolean = false,
    val likedBy: String? = null,
    val commentedBy: String? = null,
    val homepage: Boolean = false,
    val video: Boolean = false,
    val showNsfw: Boolean? = null,
    val showControversial: Boolean? = null,
    val showWarContent: Boolean? = null,
    val oldestFirst: Boolean = false,
) {
    companion object {

        const val MAX_PAGE_SIZE: Int = 50
    }
}

internal fun FeedQuery.toQueryParameters(): List<Pair<String, String>> = buildList {
    add("orderBy" to sort.orderBy)
    add("orderDir" to if (oldestFirst) "asc" else "desc")
    add("period" to period.wire)
    add("page" to page.coerceAtLeast(1).toString())
    add("limit" to pageSize.coerceIn(1, FeedQuery.MAX_PAGE_SIZE).toString())
    tags.map(::cleanTagName).filter { it.isNotEmpty() }.distinct().forEach { add("tags[]" to it) }
    types.filter { it != PostType.Unknown }.distinct().forEach { add("type[]" to it.wire) }
    community?.trim()?.takeIf { it.isNotEmpty() }?.let { add("community" to it) }
    search?.trim()?.takeIf { it.isNotEmpty() }?.let { add("query" to it) }
    users.map(::cleanUsername).filter { it.isNotEmpty() }.distinct().forEach { add("users[]" to it) }
    if (followed) add("followed" to "1")
    if (favorited) add("favorited" to "1")
    likedBy?.let(::cleanUsername)?.takeIf { it.isNotEmpty() }?.let { add("likedBy" to it) }
    commentedBy?.let(::cleanUsername)?.takeIf { it.isNotEmpty() }?.let { add("commentedBy" to it) }
    if (homepage) add("homepage" to "1")
    if (video) add("video" to "1")
    showNsfw?.let { add("showNsfw" to if (it) "1" else "0") }
    showControversial?.let { add("showControversial" to if (it) "1" else "0") }
    showWarContent?.let { add("showWarContent" to if (it) "1" else "0") }
}
