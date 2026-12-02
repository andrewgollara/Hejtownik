package pl.hejtownik.android.settings

import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.repo.Period

enum class HomeChoice(val stored: String, val view: FeedView?) {
    Account("account", null),
    Homepage("homepage", FeedView.Homepage),
    Hot("hot", FeedView.Hot),
    Top("top", FeedView.Top),
    Commented("commented", FeedView.Commented),
    New("new", FeedView.New),
    Followed("followed", FeedView.Followed),
    Saved("saved", FeedView.Saved),
    Random("random", FeedView.Random),
    Links("links", FeedView.New),
    ;

    fun resolve(loggedIn: Boolean, accountSort: DefaultSort?): HomeTarget {
        val target = when (this) {
            Account -> if (loggedIn && accountSort != null) accountSort.toHomeTarget() else HomeTarget(FeedView.Default)
            Links -> HomeTarget(FeedView.New, typeFilter = FeedTypeFilter.Link)
            else -> HomeTarget(checkNotNull(view))
        }
        return if (target.view.needsLogin && !loggedIn) HomeTarget(FeedView.Default) else target
    }

    companion object {

        fun fromStored(value: String?): HomeChoice =
            entries.firstOrNull { it.stored == value } ?: LegacyStored[value] ?: Account

        private val LegacyStored: Map<String, HomeChoice> = mapOf("news" to Links)
    }
}

data class HomeTarget(val view: FeedView, val period: Period? = null, val typeFilter: FeedTypeFilter? = null)

internal fun DefaultSort.toHomeTarget(): HomeTarget = when (this) {
    DefaultSort.Hot3h -> HomeTarget(FeedView.Hot, Period.Hours3)
    DefaultSort.Hot6h -> HomeTarget(FeedView.Hot, Period.Hours6)
    DefaultSort.Hot12h -> HomeTarget(FeedView.Hot, Period.Hours12)
    DefaultSort.Hot24h -> HomeTarget(FeedView.Hot, Period.Hours24)
    DefaultSort.Top1d -> HomeTarget(FeedView.Top, Period.Hours24)
    DefaultSort.Top7d -> HomeTarget(FeedView.Top, Period.Week)
    DefaultSort.Top30d -> HomeTarget(FeedView.Top, Period.Month)
    DefaultSort.New -> HomeTarget(FeedView.New)
    DefaultSort.Homepage -> HomeTarget(FeedView.Homepage)
    DefaultSort.Followed -> HomeTarget(FeedView.Followed)
    DefaultSort.Random -> HomeTarget(FeedView.Random)
    DefaultSort.Favorited -> HomeTarget(FeedView.Saved)
    DefaultSort.Unknown -> HomeTarget(FeedView.Default)
}
