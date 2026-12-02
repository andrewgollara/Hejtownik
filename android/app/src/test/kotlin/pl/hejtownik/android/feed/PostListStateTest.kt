package pl.hejtownik.android.feed

import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class PostListStateTest {

    private fun item(slug: String, favorited: Boolean) =
        testPost(slug = slug, isFavorited = favorited).toFeedItem(TestNow, ZoneId.of("Europe/Warsaw"), TestFeedStrings, revealed = false)

    private fun content(vararg items: FeedItem, endReached: Boolean = false) =
        PostListState(items = items.toList(), loadState = FeedLoadState.Content, endReached = endReached)

    @Test
    fun aPostThatIsNoLongerSavedIsLeftOut() {
        val list = content(item("a", true), item("b", false), item("c", true))
        assertEquals(listOf("a", "c"), list.withoutUnsaved().items.map { it.slug })
    }

    @Test
    fun theOrderOfTheSavedPostsIsKept() {
        val list = content(item("z", true), item("m", true), item("a", true))
        assertEquals(listOf("z", "m", "a"), list.withoutUnsaved().items.map { it.slug })
    }

    @Test
    fun aListThatLostNothingIsReturnedAsItIsSoNothingIsDrawnAgain() {
        val list = content(item("a", true), item("b", true))
        assertSame(list, list.withoutUnsaved())
    }

    @Test
    fun whenTheLastSavedPostGoesAndNothingFollowsTheListIsEmpty() {
        val list = content(item("a", false), item("b", false), endReached = true)
        val shown = list.withoutUnsaved()
        assertEquals(FeedLoadState.Empty, shown.loadState)
        assertEquals(emptyList(), shown.items)
    }

    @Test
    fun whenTheLastSavedPostGoesButMorePagesFollowTheListStaysContentSoTheNextPageIsAskedFor() {
        val list = content(item("a", false), endReached = false)
        val shown = list.withoutUnsaved()
        assertEquals(FeedLoadState.Content, shown.loadState)
        assertEquals(emptyList(), shown.items)
    }

    @Test
    fun theOtherStatesAreNotTouched() {
        val loading = PostListState(items = emptyList(), loadState = FeedLoadState.Initial)
        assertSame(loading, loading.withoutUnsaved())
        val failed = PostListState(loadState = FeedLoadState.Error(FeedError.Network))
        assertSame(failed, failed.withoutUnsaved())
        val refreshing = content(item("a", true), item("b", false)).copy(refreshing = true, appending = true)
        val shown = refreshing.withoutUnsaved()
        assertEquals(true, shown.refreshing)
        assertEquals(true, shown.appending)
    }
}
