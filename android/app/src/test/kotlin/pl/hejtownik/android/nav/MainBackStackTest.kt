package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MainBackStackTest {

    private fun stack(vararg keys: NavKey): MutableList<NavKey> = mutableListOf(*keys)

    @Test
    fun startsOnFeed() {
        val s = stack(MainDestination.Feed)
        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(s))
        assertEquals(0, MainBackStack.selectedIndex(s))
    }

    @Test
    fun selectingATabPutsItAboveFeed() {
        val s = stack(MainDestination.Feed)
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications), s)
        assertEquals(1, MainBackStack.selectedIndex(s))
    }

    @Test
    fun switchingTabsReplacesTheTopInsteadOfStacking() {
        val s = stack(MainDestination.Feed)
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        MainBackStack.selectTopLevel(s, MainDestination.Profile)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), s)
        assertEquals(2, MainBackStack.selectedIndex(s))
    }

    @Test
    fun selectingFeedClearsEverythingAboveIt() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.selectTopLevel(s, MainDestination.Feed)
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)
    }

    @Test
    fun selectingTheCurrentTabIsIdempotent() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.selectTopLevel(s, MainDestination.Profile)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), s)
    }

    @Test
    fun backFromSecondaryTabReturnsToFeed() {
        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        s.removeLastOrNull()
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)
        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(s))

        assertEquals(1, s.size)
    }

    @Test
    fun emptyOrForeignStackFallsBackToFeed() {
        val s = stack()
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications), s)
        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(emptyList()))
    }



    @Test
    fun openingAPostPushesItAboveTheCurrentScreenAndLeavesTheTabAlone() {
        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openPost(s, "ala-ma-kota"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, PostDetail("ala-ma-kota")), s)
        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(s))
        assertEquals(0, MainBackStack.selectedIndex(s))
    }

    @Test
    fun aPostOpenedFromANotificationSaysSoInItsEntry() {
        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openPost(s, "ala-ma-kota", fromNotification = true))
        assertEquals(listOf<NavKey>(MainDestination.Feed, PostDetail("ala-ma-kota", fromNotification = true)), s)

        assertFalse(MainBackStack.openPost(s, "ala-ma-kota", fromNotification = true))
        assertFalse(MainBackStack.openPost(s, "ala-ma-kota"))
    }

    @Test
    fun anOrdinaryPostEntryIsNotFromANotification() {
        assertFalse(PostDetail("a").fromNotification)
    }

    @Test
    fun openingTheSamePostTwiceIsOneEntryButADifferentPostStacks() {

        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openPost(s, "a"))
        assertFalse(MainBackStack.openPost(s, "a"))
        assertTrue(MainBackStack.openPost(s, "b"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, PostDetail("a"), PostDetail("b")), s)
    }

    @Test
    fun aPostOpenedFromAnotherTabKeepsThatTabSelected() {
        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        MainBackStack.openPost(s, "a")
        assertEquals(MainDestination.Notifications, MainBackStack.currentTopLevel(s))
        assertEquals(1, MainBackStack.selectedIndex(s))
    }

    @Test
    fun selectingATabDropsEveryPostScreen() {
        val s = stack(MainDestination.Feed, PostDetail("a"), PostDetail("b"))
        MainBackStack.selectTopLevel(s, MainDestination.Feed)
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)

        MainBackStack.openPost(s, "c")
        MainBackStack.selectTopLevel(s, MainDestination.Profile)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), s)
    }

    @Test
    fun backFromAPostReturnsToTheFeed() {
        val s = stack(MainDestination.Feed)
        MainBackStack.openPost(s, "a")
        s.removeLastOrNull()
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)
    }

    @Test
    fun theFeedIsOnTopOnlyWithNothingAboveIt() {
        assertTrue(MainBackStack.isFeedOnTop(stack(MainDestination.Feed)))
        assertFalse(MainBackStack.isFeedOnTop(stack(MainDestination.Feed, PostDetail("a"))))
        assertFalse(MainBackStack.isFeedOnTop(stack(MainDestination.Feed, MainDestination.Profile)))
        assertFalse(MainBackStack.isFeedOnTop(emptyList()))
    }



    @Test
    fun theShellChromeShowsOnEveryTab() {
        assertTrue(MainBackStack.showsShellChrome(stack(MainDestination.Feed)))
        assertTrue(MainBackStack.showsShellChrome(stack(MainDestination.Feed, MainDestination.Notifications)))
        assertTrue(MainBackStack.showsShellChrome(stack(MainDestination.Feed, MainDestination.Profile)))
    }

    @Test
    fun thePostScreenOwnsItsChromeSoTheShellHidesItsOwn() {
        assertFalse(MainBackStack.showsShellChrome(stack(MainDestination.Feed, PostDetail("a"))))
        assertFalse(MainBackStack.showsShellChrome(stack(MainDestination.Feed, MainDestination.Profile, PostDetail("a"), PostDetail("b"))))
    }

    @Test
    fun theShellChromeComesBackWhenThePostScreenIsPopped() {
        val s = stack(MainDestination.Feed)
        MainBackStack.openPost(s, "a")
        assertFalse(MainBackStack.showsShellChrome(s))
        s.removeLastOrNull()
        assertTrue(MainBackStack.showsShellChrome(s))
    }

    @Test
    fun anEmptyStackStillShowsTheChromeBecauseTheShellFallsBackToFeed() {
        assertTrue(MainBackStack.showsShellChrome(emptyList()))
    }

    @Test
    fun aTabTapDropsEveryPostScreenSoTheChromeReturnsWithIt() {
        val s = stack(MainDestination.Feed, PostDetail("a"))
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        assertTrue(MainBackStack.showsShellChrome(s))
    }

    @Test
    fun aPostKeyIsNotATab() {

        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(stack(MainDestination.Feed, PostDetail("a"))))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications, MainDestination.Profile), mainTabs)
    }



    @Test
    fun openingAProfileOrATagPushesItAndHidesTheShellChrome() {
        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openProfile(s, "kasia"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, UserProfile("kasia")), s)
        assertFalse(MainBackStack.showsShellChrome(s), "a profile draws its own top bar, like the post screen")
        assertFalse(MainBackStack.isFeedOnTop(s), "so the floating action button goes too")

        s.removeLastOrNull()
        assertTrue(MainBackStack.openTag(s, "kotlin"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, TagPage("kotlin")), s)
        assertFalse(MainBackStack.showsShellChrome(s))
        assertFalse(MainBackStack.isFeedOnTop(s))
    }

    @Test
    fun theNameIsCleanedBeforeItIsPushedAndAHostileOneIsNotPushedAtAll() {
        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openProfile(s, "@kasia"))
        assertTrue(MainBackStack.openTag(s, "#kotlin"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, UserProfile("kasia"), TagPage("kotlin")), s)

        for (bad in listOf("", "..", "a/b", "a b", "x?y")) {
            assertFalse(MainBackStack.openProfile(s, bad), "profile [$bad]")
            assertFalse(MainBackStack.openTag(s, bad), "tag [$bad]")
        }
        assertEquals(3, s.size, "nothing else was pushed")
    }

    @Test
    fun theSameProfileOrTagTwiceInARowIsOneEntryButADifferentOneStacks() {

        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openProfile(s, "Fox"))
        assertFalse(MainBackStack.openProfile(s, "Fox"))
        assertFalse(MainBackStack.openProfile(s, "@fox"))
        assertTrue(MainBackStack.openProfile(s, "kasia"))
        assertTrue(MainBackStack.openTag(s, "kot"))
        assertFalse(MainBackStack.openTag(s, "#KOT"))
        assertTrue(MainBackStack.openTag(s, "pies"))
        assertEquals(
            listOf<NavKey>(MainDestination.Feed, UserProfile("Fox"), UserProfile("kasia"), TagPage("kot"), TagPage("pies")),
            s,
        )
    }

    @Test
    fun aDeepChainOfPostsProfilesAndTagsUnwindsOneBackAtATime() {

        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        MainBackStack.openPost(s, "p1")
        MainBackStack.openProfile(s, "kasia")
        MainBackStack.openPost(s, "p2")
        MainBackStack.openTag(s, "kotlin")
        MainBackStack.openProfile(s, "jan")
        assertEquals(7, s.size)
        assertFalse(MainBackStack.showsShellChrome(s))
        assertEquals(MainDestination.Notifications, MainBackStack.currentTopLevel(s), "the tab it started from stays selected")
        assertEquals(1, MainBackStack.selectedIndex(s))

        val unwound = mutableListOf<NavKey>()
        while (s.size > 2) unwound += s.removeLast()
        assertEquals(
            listOf<NavKey>(UserProfile("jan"), TagPage("kotlin"), PostDetail("p2"), UserProfile("kasia"), PostDetail("p1")),
            unwound,
        )
        assertTrue(MainBackStack.showsShellChrome(s), "the tab's chrome returns when the last one is popped")
    }

    @Test
    fun aTabTapDropsEveryProfileAndTagScreen() {
        val s = stack(MainDestination.Feed, UserProfile("kasia"), TagPage("kot"), PostDetail("a"))
        MainBackStack.selectTopLevel(s, MainDestination.Profile)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile), s)
        assertTrue(MainBackStack.showsShellChrome(s))
    }

    @Test
    fun aProfileKeyIsNotATab() {

        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(stack(MainDestination.Feed, UserProfile("kasia"))))
        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(stack(MainDestination.Feed, TagPage("kot"))))
    }



    @Test
    fun openingTheSearchPushesItOnceAndHidesTheShellChrome() {
        val s = mutableListOf<NavKey>(MainDestination.Feed)
        assertTrue(MainBackStack.openSearch(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, SearchPage), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the search draws its own bar")
        assertFalse(MainBackStack.openSearch(s), "a double tap is one entry")
        assertEquals(2, s.size)
    }

    @Test
    fun openingTheUsersDirectoryPushesItOnceAndHidesTheShellChrome() {
        val s = mutableListOf<NavKey>(MainDestination.Feed)
        assertTrue(MainBackStack.openUsersDirectory(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, UsersDirectory), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the directory draws its own bar")
        assertFalse(MainBackStack.openUsersDirectory(s), "a double tap is one entry")
        MainBackStack.openProfile(s, "kasia")
        s.removeLastOrNull()
        assertEquals(UsersDirectory, s.last(), "Back from a profile returns to the directory")
    }

    @Test
    fun theDrawerOpensTheCommunitiesHubOnceAndACommunityOpensOnTopOfIt() {
        val s = mutableListOf<NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(s, DrawerTarget.Communities))
        assertEquals(listOf<NavKey>(MainDestination.Feed, CommunitiesHub), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the hub draws its own bar")
        assertFalse(MainBackStack.openCommunities(s), "a double tap is one entry")
        MainBackStack.openCommunity(s, "hydepark")
        assertEquals(CommunityPage("hydepark"), s.last())
        s.removeLast()
        assertEquals(CommunitiesHub, s.last(), "Back from a community returns to the list")
    }

    @Test
    fun theDrawerOpensTheUsersDirectory() {
        val s = mutableListOf<NavKey>(MainDestination.Feed)
        assertNull(MainDrawer.select(s, DrawerTarget.UsersDirectory))
        assertEquals(UsersDirectory, s.last())
    }

    @Test
    fun aPostOpenedFromTheSearchUnwindsBackToIt() {
        val s = mutableListOf<NavKey>(MainDestination.Feed)
        MainBackStack.openSearch(s)
        MainBackStack.openPost(s, "p1")
        MainBackStack.openProfile(s, "kasia")
        s.removeLastOrNull()
        s.removeLastOrNull()
        assertEquals(SearchPage, s.last())
    }

    @Test
    fun aTabTapDropsTheSearchScreen() {
        val s = mutableListOf<NavKey>(MainDestination.Feed)
        MainBackStack.openSearch(s)
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications), s)
    }

    @Test
    fun openingTheSavedPostsPushesThemOnceAndHidesTheShellChrome() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        assertTrue(MainBackStack.openSavedPosts(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, SavedPosts), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the screen draws its own top bar, like a profile")
        assertFalse(MainBackStack.isFeedOnTop(s))
        assertEquals(MainDestination.Profile, MainBackStack.currentTopLevel(s), "the tab it was opened from stays selected")

        assertFalse(MainBackStack.openSavedPosts(s), "a double tap is one entry")
        assertEquals(3, s.size)

        s.removeLastOrNull()
        assertTrue(MainBackStack.showsShellChrome(s), "Back returns to the profile with its bottom bar")
    }

    @Test
    fun aPostOpenedFromTheSavedPostsUnwindsBackToThem() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.openSavedPosts(s)
        MainBackStack.openPost(s, "p1")
        MainBackStack.openProfile(s, "kasia")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, SavedPosts, PostDetail("p1"), UserProfile("kasia")), s)
        s.removeLastOrNull()
        s.removeLastOrNull()
        assertEquals(SavedPosts, s.last())
    }

    @Test
    fun aTabTapDropsTheSavedPostsScreen() {
        val s = stack(MainDestination.Feed, MainDestination.Profile, SavedPosts)
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications), s)
    }



    @Test
    fun settingsOpenFromTheProfileTabOnceAndHideTheShellChrome() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        assertTrue(MainBackStack.openSettings(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, Settings), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the screen draws its own top bar")
        assertEquals(MainDestination.Profile, MainBackStack.currentTopLevel(s), "the tab it was opened from stays selected")

        assertFalse(MainBackStack.openSettings(s), "a double tap is one entry")
        assertEquals(3, s.size)

        s.removeLastOrNull()
        assertTrue(MainBackStack.showsShellChrome(s), "Back returns to the profile with its bottom bar")
    }

    @Test
    fun theMemorialTextsEditorStacksOnSettingsOnceAndHasItsOwnBar() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.openSettings(s)
        assertTrue(MainBackStack.openMemorialTexts(s))
        assertFalse(MainBackStack.openMemorialTexts(s), "a double tap opens one editor")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, Settings, MemorialTextsEditor), s)
        assertFalse(MainBackStack.showsShellChrome(s))
        s.removeLastOrNull()
        assertEquals(Settings, s.last())
    }

    @Test
    fun theRouteScreenStacksOnSettingsOnceAndHasItsOwnBar() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.openSettings(s)
        assertTrue(MainBackStack.openRouteSettings(s))
        assertFalse(MainBackStack.openRouteSettings(s), "a double tap opens one screen")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, Settings, pl.hejtownik.android.nav.RouteSettings), s)
        assertFalse(MainBackStack.showsShellChrome(s))
        s.removeLastOrNull()
        assertEquals(Settings, s.last())
    }

    @Test
    fun theProfilePicturesScreenStacksOnSettingsOnceAndHasItsOwnBar() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.openSettings(s)
        assertTrue(MainBackStack.openProfileImages(s))
        assertFalse(MainBackStack.openProfileImages(s), "a double tap opens one screen")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, Settings, ProfileImages), s)
        assertFalse(MainBackStack.showsShellChrome(s))
        s.removeLastOrNull()
        assertEquals(Settings, s.last())
    }

    @Test
    fun theLicencesAndTheLoreGuideStackOnSettingsAndUnwindOneByOne() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.openSettings(s)
        assertTrue(MainBackStack.openLicenses(s))
        assertFalse(MainBackStack.openLicenses(s))
        s.removeLastOrNull()
        assertTrue(MainBackStack.openLoreGuide(s, celebrate = true))
        assertFalse(MainBackStack.openLoreGuide(s, celebrate = true), "a double tap opens one guide")
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, Settings, LoreGuide(celebrate = true)), s)
        assertFalse(MainBackStack.showsShellChrome(s))
        s.removeLastOrNull()
        assertEquals(Settings, s.last())
    }

    @Test
    fun theAboutScreenStacksOnSettingsOpensTheLicencesAndUnwindsOneByOne() {
        val s = stack(MainDestination.Feed, MainDestination.Profile)
        MainBackStack.openSettings(s)
        assertTrue(MainBackStack.openAbout(s))
        assertFalse(MainBackStack.openAbout(s), "a double tap opens one screen")
        assertFalse(MainBackStack.showsShellChrome(s))
        assertTrue(MainBackStack.openLicenses(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Profile, Settings, About, Licenses), s)
        s.removeLastOrNull()
        assertEquals(About, s.last())
        s.removeLastOrNull()
        assertEquals(Settings, s.last())
    }

    @Test
    fun aTabTapDropsEverythingOfSettings() {
        val s = stack(MainDestination.Feed, MainDestination.Profile, Settings, Licenses)
        MainBackStack.selectTopLevel(s, MainDestination.Notifications)
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications), s)
    }



    @Test
    fun openingTheComposerPushesItOnTheFeedAndHidesTheShellChrome() {
        val s = stack(MainDestination.Feed)
        assertTrue(MainBackStack.openCompose(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, ComposePost), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the composer is full screen, like the post screen")
        assertFalse(MainBackStack.isFeedOnTop(s), "so the floating action button goes too")
    }

    @Test
    fun openingTheComposerTwiceIsOneEntry() {
        val s = stack(MainDestination.Feed)
        MainBackStack.openCompose(s)
        assertFalse(MainBackStack.openCompose(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, ComposePost), s)
    }

    @Test
    fun backFromTheComposerReturnsToTheFeedWithItsChrome() {
        val s = stack(MainDestination.Feed)
        MainBackStack.openCompose(s)
        s.removeLastOrNull()
        assertEquals(listOf<NavKey>(MainDestination.Feed), s)
        assertTrue(MainBackStack.showsShellChrome(s))
        assertTrue(MainBackStack.isFeedOnTop(s))
    }

    @Test
    fun theComposerIsNotATab() {
        assertEquals(MainDestination.Feed, MainBackStack.currentTopLevel(stack(MainDestination.Feed, ComposePost)))
    }



    @Test
    fun openingTheEditorPushesItOnThePostScreenAndHidesTheShellChrome() {
        val s = stack(MainDestination.Feed, PostDetail("moj"))
        assertTrue(MainBackStack.openEditPost(s, "moj"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, PostDetail("moj"), EditPost("moj")), s)
        assertFalse(MainBackStack.showsShellChrome(s))
        s.removeLastOrNull()
        assertEquals(PostDetail("moj"), s.last(), "a save or a cancel goes back to the post")
    }

    @Test
    fun openingTheEditorTwiceOrWithoutASlugIsNothing() {
        val s = stack(MainDestination.Feed, PostDetail("moj"))
        MainBackStack.openEditPost(s, "moj")
        assertFalse(MainBackStack.openEditPost(s, "moj"))
        assertFalse(MainBackStack.openEditPost(s, " "))
        assertEquals(3, s.size)
    }
}
