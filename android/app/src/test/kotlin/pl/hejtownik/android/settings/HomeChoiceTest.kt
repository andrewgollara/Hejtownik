package pl.hejtownik.android.settings

import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedView
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.repo.Period
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeChoiceTest {

    @Test
    fun theStoredWordsAreFixedAndAnythingElseFollowsTheAccount() {
        assertEquals(
            listOf("account", "homepage", "hot", "top", "commented", "new", "followed", "saved", "random", "links"),
            HomeChoice.entries.map { it.stored },
            "these words are on disk: renaming one loses the choice",
        )
        for (choice in HomeChoice.entries) assertEquals(choice, HomeChoice.fromStored(choice.stored))
        for (stored in listOf(null, "", "HOT", "kanal", "7")) assertEquals(HomeChoice.Account, HomeChoice.fromStored(stored), "stored=$stored")
    }

    @Test
    fun everyViewOfTheSwitcherCanBeTheHomeViewAndSoCanTheZnaleziska() {
        val offered = HomeChoice.entries.mapNotNull { it.view }.toSet()
        assertEquals(FeedView.entries.toSet(), offered, "a view of the switcher that cannot be chosen as home")
        assertTrue(HomeChoice.Links in HomeChoice.entries)
    }

    @Test
    fun anExplicitChoiceOpensItsViewForAMemberAndAGuestAlikeExceptTheViewsOfASession() {
        for (choice in HomeChoice.entries) {
            val view = choice.view ?: continue
            assertEquals(view, choice.resolve(loggedIn = true, accountSort = DefaultSort.Random).view, "member, $choice")
            val guest = choice.resolve(loggedIn = false, accountSort = null).view
            assertEquals(if (view.needsLogin) FeedView.Default else view, guest, "guest, $choice")
        }
    }

    @Test
    fun znaleziskaAreTheNewestPostsUnderTheLinkTypeFilter() {
        assertEquals(HomeTarget(FeedView.New, typeFilter = FeedTypeFilter.Link), HomeChoice.Links.resolve(loggedIn = false, accountSort = null))
        assertEquals(HomeTarget(FeedView.New, typeFilter = FeedTypeFilter.Link), HomeChoice.Links.resolve(loggedIn = true, accountSort = DefaultSort.Random))
    }

    @Test
    fun theOldStoredWordNewsStillOpensTheZnaleziska() {
        assertEquals(HomeChoice.Links, HomeChoice.fromStored("news"), "written by builds before the Newsy home choice")
    }

    @Test
    fun theAccountChoiceFollowsTheAccountsDefaultSortOfAMember() {
        val table = mapOf(
            DefaultSort.Hot3h to HomeTarget(FeedView.Hot, Period.Hours3),
            DefaultSort.Hot6h to HomeTarget(FeedView.Hot, Period.Hours6),
            DefaultSort.Hot12h to HomeTarget(FeedView.Hot, Period.Hours12),
            DefaultSort.Hot24h to HomeTarget(FeedView.Hot, Period.Hours24),
            DefaultSort.Top1d to HomeTarget(FeedView.Top, Period.Hours24),
            DefaultSort.Top7d to HomeTarget(FeedView.Top, Period.Week),
            DefaultSort.Top30d to HomeTarget(FeedView.Top, Period.Month),
            DefaultSort.New to HomeTarget(FeedView.New),
            DefaultSort.Homepage to HomeTarget(FeedView.Homepage),
            DefaultSort.Followed to HomeTarget(FeedView.Followed),
            DefaultSort.Random to HomeTarget(FeedView.Random),
            DefaultSort.Favorited to HomeTarget(FeedView.Saved),
        )
        assertEquals(DefaultSort.entries.filter { it != DefaultSort.Unknown }.toSet(), table.keys, "every known sort has a home view")
        for ((sort, target) in table) assertEquals(target, HomeChoice.Account.resolve(loggedIn = true, accountSort = sort), "$sort")
    }

    @Test
    fun theAccountChoiceIsTheHomePageForAGuestForASortTheAppDoesNotKnowAndBeforeTheAccountIsRead() {
        assertEquals(HomeTarget(FeedView.Homepage), HomeChoice.Account.resolve(loggedIn = false, accountSort = DefaultSort.Top7d))
        assertEquals(HomeTarget(FeedView.Homepage), HomeChoice.Account.resolve(loggedIn = true, accountSort = DefaultSort.Unknown))
        assertEquals(HomeTarget(FeedView.Homepage), HomeChoice.Account.resolve(loggedIn = true, accountSort = null))
    }
}
