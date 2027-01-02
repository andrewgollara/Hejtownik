package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.FeedTypeFilter
import pl.hejtownik.android.feed.FeedView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainDrawerTest {

    private fun stack(vararg keys: NavKey): MutableList<NavKey> = mutableListOf(*keys)

    private val allEntries: List<DrawerEntry> = drawerSections.flatMap { it.entries }

    @Test
    fun theScrollingPartHasMojeThenOdkrywaj() {
        assertEquals(listOf(R.string.drawer_section_my, R.string.drawer_section_discover), drawerSections.map { it.title })
        assertEquals(
            listOf(
                DrawerTarget.Profile,
                DrawerTarget.Messages,
                DrawerTarget.Notifications,
                DrawerTarget.Quests,
                DrawerTarget.FeedViewOf(FeedView.Saved),
                DrawerTarget.FeedViewOf(FeedView.Followed),
                DrawerTarget.Drafts,
            ),
            drawerSections[0].entries.map { it.target },
            "Moje: Profil, Wiadomości, Powiadomienia, Wyzwania, Zapisane, Obserwowane, Szkice",
        )
        assertEquals(
            listOf(DrawerTarget.Communities, DrawerTarget.Search, DrawerTarget.UsersDirectory, DrawerLinks, DrawerTarget.Videos),
            drawerSections[1].entries.map { it.target },
            "Odkrywaj: Społeczności (above Znaleziska and its neighbours), Szukaj, Użytkownicy, Znaleziska and Filmy",
        )
    }

    @Test
    fun filmyPushesTheVideoPagerOnTopOfTheTabAndAsksNothingOfTheFeed() {
        val s = mutableListOf<androidx.navigation3.runtime.NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(s, DrawerTarget.Videos))
        assertEquals(listOf<androidx.navigation3.runtime.NavKey>(MainDestination.Feed, VideoFeedPage), s)
        assertNull(MainDrawer.select(s, DrawerTarget.Videos))
        assertEquals(2, s.size, "a double tap is one entry")
    }

    @Test
    fun theBottomOfTheDrawerIsPinnedAndHoldsSettingsAndAbout() {
        assertEquals(R.string.drawer_section_app, drawerPinnedSection.title)
        assertEquals(
            listOf(DrawerTarget.Settings, DrawerTarget.About),
            drawerPinnedSection.entries.map { it.target },
        )
    }

    @Test
    fun theFeedViewsMovedToTheFeedControlsAreNotInTheDrawerAnyMore() {
        val views = allEntries.map { it.target }.filterIsInstance<DrawerTarget.FeedViewOf>()
        assertEquals(
            listOf(DrawerTarget.FeedViewOf(FeedView.Saved), DrawerTarget.FeedViewOf(FeedView.Followed), DrawerLinks),
            views,
            "only the person's own lists and Znaleziska stay; Gorące, Najlepsze, Nowe, Losowe live on the feed's own controls",
        )
    }

    @Test
    fun everyEntryHasAnIconAndNoTargetIsListedTwice() {
        val everything = allEntries + drawerPinnedSection.entries
        assertEquals(everything.size, everything.map { it.target }.toSet().size, "one entry per target")
        assertEquals(everything.size, everything.map { it.label }.toSet().size, "one label per entry")


        assertEquals(everything.size, everything.map { it.icon }.toSet().size, "one icon per entry")
        assertEquals(DrawerIcon.Followed, everything.single { it.target == DrawerTarget.FeedViewOf(FeedView.Followed) }.icon)
    }

    @Test
    fun notificationsAndMessagesEachCarryTheirOwnUnreadCount() {
        val counting = (allEntries + drawerPinnedSection.entries).filter { it.badge != null }.associate { it.target to it.badge }
        assertEquals(
            mapOf<DrawerTarget, DrawerBadge?>(DrawerTarget.Notifications to DrawerBadge.Notifications, DrawerTarget.Messages to DrawerBadge.Messages),
            counting,
        )
        val counts = DrawerCounts(notifications = 7, messages = 2)
        assertEquals(7, counts.of(DrawerBadge.Notifications), "the bell's number is the notifications'")
        assertEquals(2, counts.of(DrawerBadge.Messages), "the messages entry must not show the notifications number")
    }

    @Test
    fun theCommandCenterEntryCarriesThePendingReportsCountAndNothingElseDoes() {
        val entry = moderationDrawerSection.entries.filter { it.target == DrawerTarget.CommandCenter }
        assertTrue(entry.isNotEmpty() && entry.all { it.badge == DrawerBadge.Pending }, "the staff entry shows the pending count")
        val others = (allEntries + drawerPinnedSection.entries + moderationDrawerSection.entries).filter { it.target != DrawerTarget.CommandCenter }
        assertTrue(others.none { it.badge == DrawerBadge.Pending }, "no other entry shows it")
        val counts = DrawerCounts(notifications = 7, messages = 2, pending = 31)
        assertEquals(31, counts.of(DrawerBadge.Pending))
        assertEquals(7, counts.of(DrawerBadge.Notifications), "the pending count never leaks into the bell")
    }

    @Test
    fun theAboutEntryOpensTheAboutScreenOnTopOfTheTab() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        assertNull(MainDrawer.select(s, DrawerTarget.About))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, About), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the screen draws its own bar with a back arrow")
    }

    @Test
    fun aFeedViewFromAnotherTabGoesToTheFeedAndAsksForThatView() {
        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        val request = MainDrawer.select(s, DrawerTarget.FeedViewOf(FeedView.Hot))
        assertEquals(FeedRequest(FeedView.Hot, TypeRequest.UseAccountDefault), request, "an explicit pick (Znaleziska) is not carried over")
        assertNull(request?.pickedType)
        assertEquals(listOf<NavKey>(MainDestination.Feed), s, "Notifications is dropped: the same rule as the bottom bar's Feed tab")
    }

    @Test
    fun aFeedViewOnTheFeedKeepsTheStackAndAsksForThatView() {
        val s = stack(MainDestination.Feed)
        assertEquals(FeedRequest(FeedView.Random, TypeRequest.UseAccountDefault), MainDrawer.select(s, DrawerTarget.FeedViewOf(FeedView.Random)))
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)
    }

    @Test
    fun znaleziskaGoToTheFeedAndAskForTheHomePageWithTheLinkFilter() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        val request = MainDrawer.select(s, DrawerLinks)
        assertEquals(FeedRequest(FeedView.Homepage, TypeRequest.Pick(FeedTypeFilter.Link)), request, "an explicit pick of the type filter Link, as on the filter bar")
        assertEquals(FeedTypeFilter.Link, request?.pickedType)
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)
    }

    @Test
    fun everyOtherFeedEntryDropsAPickInsteadOfKeepingIt() {
        for (target in listOf(FeedView.Homepage, FeedView.Hot, FeedView.New, FeedView.Random).map { DrawerTarget.FeedViewOf(it) }) {
            val request = MainDrawer.select(stack(MainDestination.Feed), target)
            assertEquals(TypeRequest.UseAccountDefault, request?.type, "${target.view}: starts from the account's default kind of post")
            assertNull(request?.pickedType)
        }
    }

    @Test
    fun znaleziskaAreMarkedOnlyWhenTheHomePageShowsThePickOfTheLinkFilter() {
        val feed = stack(MainDestination.Feed)
        assertEquals(DrawerLinks, MainDrawer.selectedTarget(feed, FeedView.Homepage, FeedTypeFilter.Link))
        assertEquals(DrawerTarget.FeedViewOf(FeedView.Homepage), MainDrawer.selectedTarget(feed, FeedView.Homepage, null), "an account default of links is no pick")
        assertEquals(DrawerTarget.FeedViewOf(FeedView.Homepage), MainDrawer.selectedTarget(feed, FeedView.Homepage, FeedTypeFilter.Discussion))
        assertEquals(DrawerTarget.FeedViewOf(FeedView.Hot), MainDrawer.selectedTarget(feed, FeedView.Hot, FeedTypeFilter.Link), "another view keeps its own entry")
    }

    @Test
    fun notificationsAndProfileSelectTheirTabsLikeTheToolbar() {
        val s = stack(MainDestination.Feed)
        assertNull(MainDrawer.select(s, DrawerTarget.Notifications), "a tab asks nothing of the feed")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications), s)
        assertNull(MainDrawer.select(s, DrawerTarget.Profile))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), s)
        assertNull(MainDrawer.select(s, DrawerTarget.Profile), "the tab already open stays one entry")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), s)
    }

    @Test
    fun settingsOpenOnTopOfTheCurrentTabSoBackComesBackToIt() {
        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        assertNull(MainDrawer.select(s, DrawerTarget.Settings))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications, Settings), s)
        s.removeLastOrNull()
        assertEquals(MainDestination.Notifications, s.last())
    }

    @Test
    fun searchOpensOnTopOfTheCurrentTabSoBackComesBackToIt() {
        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        assertNull(MainDrawer.select(s, DrawerTarget.Search), "the search asks nothing of the feed")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications, SearchPage), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the search draws its own bar with a back arrow")
        assertNull(MainDrawer.select(s, DrawerTarget.Search), "a double tap is one entry")
        assertEquals(3, s.size)
        s.removeLastOrNull()
        assertEquals(MainDestination.Notifications, s.last())
    }

    @Test
    fun theSearchScreenIsNoEntryTheDrawerMarks() {
        assertNull(MainDrawer.selectedTarget(stack(MainDestination.Feed, SearchPage), FeedView.Hot), "no tab is on top: nothing is marked")
    }

    @Test
    fun theLoreLibraryIsNotInTheDrawerAnyMoreItLivesInTheEliteOptions() {
        val names = (allEntries + drawerPinnedSection.entries).map { it.target.toString() }
        assertEquals(emptyList(), names.filter { "Lore" in it }, "the lore library is behind the elite options")
    }

    @Test
    fun theSelectedEntryFollowsTheTabAndTheShownFeedView() {
        val feed = stack(MainDestination.Feed)
        assertEquals(DrawerTarget.FeedViewOf(FeedView.Top), MainDrawer.selectedTarget(feed, FeedView.Top))
        val notifications = stack(MainDestination.Feed, MainDestination.Notifications)
        assertEquals(DrawerTarget.Notifications, MainDrawer.selectedTarget(notifications, FeedView.Top))
        val profile = stack(MainDestination.Feed, MainDestination.Profile)
        assertEquals(DrawerTarget.Profile, MainDrawer.selectedTarget(profile, FeedView.Top))
    }

    @Test
    fun noEntryIsSelectedWhileAScreenOtherThanATabIsOnTop() {
        assertNull(MainDrawer.selectedTarget(stack(MainDestination.Feed, Settings), FeedView.Hot))
        assertNull(MainDrawer.selectedTarget(stack(MainDestination.Feed, PostDetail("a")), FeedView.Hot))
    }

    @Test
    fun theViewTheFeedDoesNotOfferInTheDrawerIsStillTheSelectedOneWhenItIsShown() {

        assertEquals(DrawerTarget.FeedViewOf(FeedView.Commented), MainDrawer.selectedTarget(stack(MainDestination.Feed), FeedView.Commented))
        assertTrue(allEntries.none { (it.target as? DrawerTarget.FeedViewOf)?.view == FeedView.Commented })
    }
}
