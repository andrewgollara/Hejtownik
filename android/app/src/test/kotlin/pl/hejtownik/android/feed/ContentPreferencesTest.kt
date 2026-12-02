package pl.hejtownik.android.feed

import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.core.model.PostType
import pl.hejtownik.core.repo.FeedQuery
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ContentPreferencesTest {

    private val everyone = listOf(FeedView.Homepage, FeedView.Hot, FeedView.Top, FeedView.Commented, FeedView.New, FeedView.Random)

    @Test
    fun aGuestHasNoPreferencesAndAsksForNothingExtra() {
        val none = ContentPreferences.of(null)
        assertTrue(none.settled)
        assertNull(none.showNsfw)
        assertNull(none.showControversial)
        assertNull(none.showWarContent)
        assertTrue(none.blurNsfw, "a guest keeps NSFW posts masked")
        assertTrue(none.showRanksInComments)
        val query = FeedQuery()
        for (view in everyone) assertEquals(query, none.shape(query, view), "$view")
    }

    @Test
    fun aMembersSwitchesBecomeTheQueryFlagsOnTheViewsWhereTheyApply() {
        val prefs = ContentPreferences.of(AccountSettings(showNsfw = true, showControversial = false, showWarContent = true))
        for (view in everyone) {
            val query = prefs.shape(FeedQuery(), view)
            assertEquals(true, query.showNsfw, "$view")
            assertEquals(false, query.showControversial, "$view")
            assertEquals(true, query.showWarContent, "$view")
        }
    }

    private val keysOfTheFlags = setOf("show_nsfw", "show_controversial", "show_war_content", "default_sort", "default_post_type")

    @Test
    fun anAnswerWithoutTheContentKeysSendsNothingSoTheServersDefaultApplies() {

        val prefs = ContentPreferences.of(AccountSettings(sentKeys = emptySet()))
        val query = prefs.shape(FeedQuery(), FeedView.Homepage)
        assertNull(query.showNsfw)
        assertNull(query.showControversial)
        assertNull(query.showWarContent)
        assertNull(prefs.defaultSort, "an unsent default sort does not move the home view")
        assertEquals(DefaultPostType.All, prefs.postType)
        assertEquals(emptyList(), query.types)
        assertTrue(prefs.settled)
    }

    @Test
    fun aKeyThatIsMissingIsNotSentWhileTheOnesPresentAre() {
        val prefs = ContentPreferences.of(AccountSettings(showNsfw = true, showWarContent = false, sentKeys = setOf("show_nsfw", "show_war_content")))
        val query = prefs.shape(FeedQuery(), FeedView.New)
        assertEquals(true, query.showNsfw)
        assertNull(query.showControversial)
        assertEquals(false, query.showWarContent)
    }

    @Test
    fun keysThatAreFalseAreSentAsFalse() {
        val prefs = ContentPreferences.of(AccountSettings(showNsfw = false, showControversial = false, showWarContent = false, sentKeys = keysOfTheFlags))
        val query = prefs.shape(FeedQuery(), FeedView.Hot)
        assertEquals(false, query.showNsfw)
        assertEquals(false, query.showControversial)
        assertEquals(false, query.showWarContent)
    }

    @Test
    fun keysThatAreTrueAreSentAsTrue() {
        val prefs = ContentPreferences.of(
            AccountSettings(showNsfw = true, showControversial = true, showWarContent = true, defaultSort = DefaultSort.Top7d, sentKeys = keysOfTheFlags),
        )
        val query = prefs.shape(FeedQuery(), FeedView.Hot)
        assertEquals(true, query.showNsfw)
        assertEquals(true, query.showControversial)
        assertEquals(true, query.showWarContent)
        assertEquals(DefaultSort.Top7d, prefs.defaultSort)
    }

    @Test
    fun aFailedReadIsNoAccountAtAllAndSendsNothing() {

        val query = ContentPreferences.of(null).shape(FeedQuery(), FeedView.Homepage)
        assertNull(query.showNsfw)
        assertNull(query.showControversial)
        assertNull(query.showWarContent)
    }

    @Test
    fun followedAndSavedArePostsThePersonChoseAndKeepEverythingTheyFollowedOrSaved() {
        val prefs = ContentPreferences.of(AccountSettings(showNsfw = false, defaultPostType = DefaultPostType.Article))
        for (view in listOf(FeedView.Followed, FeedView.Saved)) {
            val query = FeedQuery(followed = view == FeedView.Followed, favorited = view == FeedView.Saved)
            assertEquals(query, prefs.shape(query, view), "$view")
        }
    }

    @Test
    fun theDefaultPostTypeIsTheTypeFilterTheFeedOpensWithAndShapeLeavesTheTypesAlone() {
        fun filter(type: DefaultPostType) = ContentPreferences.of(AccountSettings(defaultPostType = type)).typeFilter
        assertEquals(FeedTypeFilter.Article, filter(DefaultPostType.Article))
        assertEquals(FeedTypeFilter.Discussion, filter(DefaultPostType.Discussion))
        assertEquals(FeedTypeFilter.All, filter(DefaultPostType.All))
        assertEquals(FeedTypeFilter.All, filter(DefaultPostType.Unknown), "an unknown type narrows nothing")
        assertEquals(FeedTypeFilter.All, ContentPreferences.of(null).typeFilter, "a guest has none")
        val own = FeedQuery(types = listOf(PostType.Link))
        val shaped = ContentPreferences.of(AccountSettings(defaultPostType = DefaultPostType.Article)).shape(own, FeedView.New)
        assertEquals(listOf(PostType.Link), shaped.types, "the filter decides the types, not the preferences")
    }

    @Test
    fun theOtherContentSettingsAreCarriedAlong() {
        val prefs = ContentPreferences.of(AccountSettings(blurNsfw = false, showRanksInComments = false, defaultSort = DefaultSort.Top7d))
        assertFalse(prefs.blurNsfw)
        assertFalse(prefs.showRanksInComments)
        assertEquals(DefaultSort.Top7d, prefs.defaultSort)
    }

    @Test
    fun theSimilarPostsCarouselIsOnUnlessTheServerSaidItIsOff() {
        assertTrue(ContentPreferences.of(null).showSimilarPosts, "a guest")
        assertTrue(ContentPreferences.of(AccountSettings(sentKeys = emptySet())).showSimilarPosts, "a default is not an answer")
        assertTrue(ContentPreferences.of(AccountSettings(showSimilarPosts = true)).showSimilarPosts)
        assertFalse(ContentPreferences.of(AccountSettings(showSimilarPosts = false)).showSimilarPosts)
        assertEquals(ContentPreferences(), ContentPreferences(showSimilarPosts = false).affectingTheFeed(), "the switch never reloads the feed")
    }

    @Test
    fun whileTheAccountIsBeingReadThePreferencesAreNotSettled() {
        assertFalse(ContentPreferences.Loading.settled)
    }
}
