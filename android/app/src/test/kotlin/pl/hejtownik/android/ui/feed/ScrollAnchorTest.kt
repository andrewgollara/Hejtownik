package pl.hejtownik.android.ui.feed

import android.app.Application
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.center
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.keepsScrollAnchor
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScrollAnchorTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private lateinit var state: LazyListState
    private val extra = mutableStateMapOf<Int, Int>()

    private fun host(rowCount: Int = 10, firstRowHeight: Int = 200) {
        compose.setContent {
            state = rememberLazyListState()
            LazyColumn(state = state, modifier = Modifier.height(600.dp).testTag("list")) {
                items(count = rowCount, key = { "slug-$it" }) { index ->
                    val height = (if (index == 0) firstRowHeight else 200) + (extra[index] ?: 0)
                    Box(Modifier.fillMaxWidth().height(height.dp).keepsScrollAnchor(state, "slug-$index"))
                }
            }
        }
    }

    private fun topOf(index: Int): Int = state.layoutInfo.visibleItemsInfo.first { it.index == index }.offset

    private fun scrollTo(pixels: Float) {
        compose.runOnIdle { runBlocking { state.scrollBy(pixels) } }
        compose.waitForIdle()
    }

    @Test
    fun theRowBeingReadStaysPutWhenTheFirstVisibleRowGrows() {
        host()
        scrollTo(100f)
        val before = topOf(1)

        extra[0] = 300
        compose.waitForIdle()

        assertEquals(before, topOf(1))
    }

    @Test
    fun theRowBeingReadStaysPutWhenTheFirstVisibleRowShrinks() {
        host(firstRowHeight = 300)
        scrollTo(200f)
        val before = topOf(1)

        extra[0] = -50
        compose.waitForIdle()

        assertEquals(before, topOf(1))
    }

    @Test
    fun theRowBeingReadStaysPutWhenTwoRowsChangeAtOnce() {
        host()
        scrollTo(100f)
        val before = topOf(1)

        extra[0] = 100
        extra[2] = 250
        compose.waitForIdle()

        assertEquals(before, topOf(1))
    }

    @Test
    fun aRowAtTheTopOfTheListStillGrowsDownward() {
        host()
        compose.waitForIdle()
        val before = topOf(1)

        extra[0] = 300
        compose.waitForIdle()

        assertTrue(topOf(1) > before)
    }

    @Test
    fun aFirstVisibleRowThatIsTheOneBeingReadKeepsItsOwnOffset() {
        host(firstRowHeight = 1200)
        scrollTo(100f)
        val offset = state.firstVisibleItemScrollOffset

        extra[0] = 300
        compose.waitForIdle()

        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(offset, state.firstVisibleItemScrollOffset)
    }

    @Test
    fun aDragInProgressIsNotCancelledAndTheRowBeingReadStaysPut() {
        host()
        compose.onNodeWithTag("list").performTouchInput {
            down(center)
            moveBy(Offset(0f, -200f))
        }
        compose.waitForIdle()
        assertTrue(state.isScrollInProgress)
        val before = topOf(1)

        extra[0] = 300
        compose.waitForIdle()

        assertEquals(before, topOf(1))
        assertTrue(state.isScrollInProgress)
        compose.onNodeWithTag("list").performTouchInput {
            moveBy(Offset(0f, -60f))
        }
        compose.waitForIdle()
        assertEquals(before - 60, topOf(1))
        compose.onNodeWithTag("list").performTouchInput { up() }
    }

    @Test
    fun aFlingInProgressIsNotCancelledByTheChange() {
        host(rowCount = 60)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("list").performTouchInput { swipeUp(durationMillis = 80) }
        compose.mainClock.advanceTimeBy(200)
        assertTrue(state.isScrollInProgress)
        val reading = state.firstVisibleItemIndex + 2
        val before = topOf(reading)

        extra[state.firstVisibleItemIndex] = 300
        compose.mainClock.advanceTimeByFrame()

        assertTrue(state.isScrollInProgress)
        val growthPx = 300 * 3
        assertTrue(abs(topOf(reading) - before) < growthPx / 2)
    }
}
