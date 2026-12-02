package pl.hejtownik.designsystem.component

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostTopBarTest {

    @Test
    fun theBarStaysQuietWhileTheHeaderIsStillOnScreen() {
        assertFalse(postBarShowsAuthor(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 0, thresholdPx = 120))
        assertFalse(postBarShowsAuthor(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 119, thresholdPx = 120))
    }

    @Test
    fun theBarNamesTheAuthorOnceTheHeaderHasScrolledPastTheThreshold() {
        assertTrue(postBarShowsAuthor(firstVisibleItemIndex = 0, firstVisibleItemScrollOffset = 120, thresholdPx = 120))
        assertTrue(postBarShowsAuthor(firstVisibleItemIndex = 1, firstVisibleItemScrollOffset = 0, thresholdPx = 120))
        assertTrue(postBarShowsAuthor(firstVisibleItemIndex = 40, firstVisibleItemScrollOffset = 7, thresholdPx = 120))
    }
}
