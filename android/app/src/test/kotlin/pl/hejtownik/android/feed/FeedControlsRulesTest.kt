package pl.hejtownik.android.feed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FeedControlsRulesTest {

    @Test
    fun noTagAndAllTypesIsNoActiveFilter() {
        assertEquals(0, activeFilterCount(tags = emptyList(), type = FeedTypeFilter.All))
    }

    @Test
    fun everyTagCountsOnce() {
        assertEquals(3, activeFilterCount(tags = listOf("kotlin", "android", "polityka"), type = FeedTypeFilter.All))
    }

    @Test
    fun aTypeThatIsNotAllCountsAsOneMore() {
        assertEquals(1, activeFilterCount(tags = emptyList(), type = FeedTypeFilter.Link))
        assertEquals(3, activeFilterCount(tags = listOf("kotlin", "android"), type = FeedTypeFilter.Offer))
    }

    @Test
    fun aCommunityCountsAsOneMore() {
        val memy = pl.hejtownik.android.community.CommunityPick("memy", "Memy")
        assertEquals(1, activeFilterCount(tags = emptyList(), type = FeedTypeFilter.All, community = memy))
        assertEquals(4, activeFilterCount(tags = listOf("a", "b"), type = FeedTypeFilter.Link, community = memy))
    }

    @Test
    fun theViewListHasEveryViewExactlyOnceAndTheOwnOnesLast() {
        val groups = feedViewMenuGroups
        assertEquals(FeedView.entries.toSet(), groups.flatten().toSet(), "the title's list is the one place that lists the views")
        assertEquals(FeedView.entries.size, groups.flatten().size, "no view twice")
        assertEquals(2, groups.size)
        assertTrue(groups.first().none { it.needsLogin }, "the public views come first")
        assertEquals(listOf(FeedView.Followed, FeedView.Saved), groups.last(), "the person's own views are a group of their own")
        assertEquals(FeedView.Homepage, groups.first().first(), "the home page opens the list")
    }
}
