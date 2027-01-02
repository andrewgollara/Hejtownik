package pl.hejtownik.android.search

import pl.hejtownik.android.feed.PostListState
import pl.hejtownik.core.repo.PostSearchQuery

enum class SearchTab {
    Posts,
    Users,
    Communities,
    Tags,
    ;

    companion object {
        fun fromSavedName(saved: Any?): SearchTab = (saved as? String)?.let { name -> entries.firstOrNull { it.name == name } } ?: Posts
    }
}

data class SearchUiState(
    val input: String = "",
    val query: String = "",
    val tab: SearchTab = SearchTab.Posts,
    val posts: PostListState = PostListState(),
    val users: UserListState = UserListState(),
    val communities: ResultListState<CommunityResultUi> = ResultListState(),
    val tags: ResultListState<TagResultUi> = ResultListState(),
    val recent: List<String> = emptyList(),
) {
    val hasQuery: Boolean get() = query.isNotEmpty()

    val postsQueryLongEnough: Boolean get() = hasQuery && query.length >= PostSearchQuery.MIN_LENGTH

    val postsQueryTooShort: Boolean get() = hasQuery && !postsQueryLongEnough

    val queryTooShort: Boolean
        get() = hasQuery && query.length < PostSearchQuery.MIN_LENGTH && tab != SearchTab.Users
}
