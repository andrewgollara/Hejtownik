package pl.hejtownik.android.feed

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.repo.FeedQuery

data class ContentPreferences(
    val settled: Boolean = true,
    val showNsfw: Boolean? = null,
    val showControversial: Boolean? = null,
    val showWarContent: Boolean? = null,
    val blurNsfw: Boolean = true,
    val showRanksInComments: Boolean = true,
    val postType: DefaultPostType = DefaultPostType.All,
    val defaultSort: DefaultSort? = null,
    val showSimilarPosts: Boolean = true,
    val questsOff: Boolean = false,
) {

    fun shape(query: FeedQuery, view: FeedView): FeedQuery {
        if (view == FeedView.Followed || view == FeedView.Saved) return query
        return query.copy(showNsfw = showNsfw, showControversial = showControversial, showWarContent = showWarContent)
    }

    val typeFilter: FeedTypeFilter
        get() = when (postType) {
            DefaultPostType.Article -> FeedTypeFilter.Article
            DefaultPostType.Discussion -> FeedTypeFilter.Discussion
            DefaultPostType.All, DefaultPostType.Unknown -> FeedTypeFilter.All
        }

    internal fun affectingTheFeed(): ContentPreferences = copy(showRanksInComments = true, defaultSort = null, blurNsfw = true, showSimilarPosts = true, questsOff = false)

    companion object {
        val Loading = ContentPreferences(settled = false)

        fun of(settings: AccountSettings?): ContentPreferences =
            if (settings == null) {
                ContentPreferences()
            } else {
                ContentPreferences(
                    showNsfw = settings.showNsfw.takeIf { settings.sent(AccountFlag.ShowNsfw.wire) },
                    showControversial = settings.showControversial.takeIf { settings.sent(AccountFlag.ShowControversial.wire) },
                    showWarContent = settings.showWarContent.takeIf { settings.sent(AccountFlag.ShowWarContent.wire) },
                    blurNsfw = settings.blurNsfw,
                    showRanksInComments = settings.showRanksInComments,
                    postType = if (settings.sent("default_post_type")) settings.defaultPostType else DefaultPostType.All,
                    defaultSort = settings.defaultSort.takeIf { settings.sent("default_sort") },
                    showSimilarPosts = settings.showSimilarPosts || !settings.sent(AccountFlag.ShowSimilarPosts.wire),
                    questsOff = settings.questsTurnedOff,
                )
            }
    }
}

interface ContentPreferencesSource {
    val preferences: StateFlow<ContentPreferences>

    companion object {
        val None: ContentPreferencesSource = object : ContentPreferencesSource {
            override val preferences: StateFlow<ContentPreferences> = MutableStateFlow(ContentPreferences()).asStateFlow()
        }
    }
}
