package pl.hejtownik.core.repo

data class PostSearchQuery(
    val text: String,
    val page: Int = 1,
    val showNsfw: Boolean? = null,
    val showControversial: Boolean? = null,
    val showWarContent: Boolean? = null,
) {

    val trimmedText: String get() = text.trim()

    val longEnough: Boolean get() = trimmedText.length >= MIN_LENGTH

    companion object {

        const val MIN_LENGTH: Int = 2
    }
}

internal fun PostSearchQuery.toQueryParameters(): List<Pair<String, String>> = buildList {
    add("q" to trimmedText)
    add("type" to "post")
    add("page" to page.coerceAtLeast(1).toString())
    showNsfw?.let { add("showNsfw" to if (it) "1" else "0") }
    showControversial?.let { add("showControversial" to if (it) "1" else "0") }
    showWarContent?.let { add("showWarContent" to if (it) "1" else "0") }
}
