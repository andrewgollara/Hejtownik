package pl.hejtownik.android.feed

import pl.hejtownik.core.model.PostType

enum class FeedTypeFilter(val types: List<PostType>) {
    All(emptyList()),
    Discussion(listOf(PostType.Discussion)),
    Link(listOf(PostType.Link)),
    Offer(listOf(PostType.Offer)),
    Article(listOf(PostType.Article)),
    ;

    companion object {

        fun fromSavedName(saved: Any?): FeedTypeFilter? = (saved as? String)?.let { name -> entries.firstOrNull { it.name == name } }
    }
}
