package pl.hejtownik.android.feed

import pl.hejtownik.core.repo.FeedSort
import pl.hejtownik.core.repo.Period
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FeedViewTest {

    @Test
    fun theHomePageIsTheDefaultView() {

        assertEquals(FeedView.Homepage, FeedView.Default)
        assertFalse(FeedView.Default.needsLogin)
    }

    @Test
    fun onlyFollowedAndSavedNeedALogin() {

        assertEquals(setOf(FeedView.Followed, FeedView.Saved), FeedView.entries.filter { it.needsLogin }.toSet())
    }

    @Test
    fun theViewsAreOrderedAsTheSwitcherShowsThem() {
        assertEquals(
            listOf(
                FeedView.Homepage, FeedView.Hot, FeedView.Top, FeedView.Commented, FeedView.New,
                FeedView.Followed, FeedView.Saved, FeedView.Random,
            ),
            FeedView.entries,
        )
    }

    @Test
    fun hotOffersTheWebsHourWindowsAndTopTheDayWeekMonth() {
        assertEquals(listOf(Period.Hours3, Period.Hours6, Period.Hours12, Period.Hours24), FeedView.Hot.periods)
        assertEquals(listOf(Period.Hours24, Period.Week, Period.Month), FeedView.Top.periods)
        assertEquals(FeedSort.Hot, FeedView.Hot.sort)
        assertEquals(FeedSort.MostLiked, FeedView.Top.sort)
    }

    @Test
    fun theViewsWithoutAWindowOfTheirOwnOfferNoPeriod() {
        for (view in listOf(FeedView.Homepage, FeedView.New, FeedView.Followed, FeedView.Saved, FeedView.Random)) {
            assertTrue(view.periods.isEmpty(), "$view")
            assertNull(view.periodFor(Period.Week), "$view sends no period of its own")
        }
    }

    @Test
    fun aChosenPeriodIsKeptWhenTheViewOffersItAndOtherwiseTheViewFallsBackToADay() {
        assertEquals(Period.Hours6, FeedView.Hot.periodFor(Period.Hours6))
        assertEquals(Period.Hours24, FeedView.Hot.periodFor(Period.Week), "a week is not one of the hot windows")
        assertEquals(Period.Week, FeedView.Top.periodFor(Period.Week))
        assertEquals(Period.Hours24, FeedView.Top.periodFor(Period.Hours3), "3 hours is not one of the best windows")
        assertEquals(Period.All, FeedView.Commented.periodFor(Period.All))
    }

    @Test
    fun everyViewMapsToTheSortOfItsOwn() {
        val expected = mapOf(
            FeedView.Homepage to FeedSort.Newest,
            FeedView.Hot to FeedSort.Hot,
            FeedView.Top to FeedSort.MostLiked,
            FeedView.Commented to FeedSort.MostCommented,
            FeedView.New to FeedSort.Newest,
            FeedView.Followed to FeedSort.Newest,
            FeedView.Saved to FeedSort.Newest,
            FeedView.Random to FeedSort.Random,
        )
        assertEquals(FeedView.entries.toSet(), expected.keys, "a new view needs a sort and a test")
        for ((view, sort) in expected) assertEquals(sort, view.sort, "$view")
    }

    @Test
    fun aSavedViewNameThatNoLongerExistsIsNoView() {
        assertNull(FeedView.fromSavedName("NoSuchView"))
        assertNull(FeedView.fromSavedName(null))
        assertNull(FeedView.fromSavedName(7))
        assertEquals(FeedView.Saved, FeedView.fromSavedName(FeedView.Saved.name))
    }

    @Test
    fun onlyHotAndTopAreRankedViews() {

        assertEquals(setOf(FeedView.Hot, FeedView.Top), FeedView.entries.filter { it.ranked }.toSet())
    }
}
