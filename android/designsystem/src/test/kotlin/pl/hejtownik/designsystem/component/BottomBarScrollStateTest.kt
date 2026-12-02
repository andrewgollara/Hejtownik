package pl.hejtownik.designsystem.component

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BottomBarScrollStateTest {

    private fun state(height: Float = 200f) = BottomBarScrollState().also { it.heightPx = height }

    @Test
    fun theBarStartsFullyShown() {
        val s = state()
        assertEquals(0f, s.hiddenPx)
        assertEquals(200f, s.visiblePx)
        assertFalse(s.isHidden)
    }

    @Test
    fun scrollingTheListDownHidesTheBarByTheDistanceScrolled() {
        val s = state()
        s.onContentScrolled(consumedY = -60f)
        assertEquals(60f, s.hiddenPx, "a finger moving up (content moves up, negative) pushes the bar down")
        assertEquals(140f, s.visiblePx)
    }

    @Test
    fun scrollingBackUpBringsItBackAndNeverPastFullyShown() {
        val s = state()
        s.onContentScrolled(-150f)
        s.onContentScrolled(+100f)
        assertEquals(50f, s.hiddenPx)
        s.onContentScrolled(+500f)
        assertEquals(0f, s.hiddenPx, "clamped at fully shown")
    }

    @Test
    fun itNeverHidesMoreThanItsOwnHeight() {
        val s = state()
        s.onContentScrolled(-5000f)
        assertEquals(200f, s.hiddenPx)
        assertTrue(s.isHidden)
        assertEquals(0f, s.visiblePx)
    }

    @Test
    fun aListThatDidNotMoveChangesNothing() {
        val s = state()
        s.onContentScrolled(-80f)
        s.onContentScrolled(0f)
        assertEquals(80f, s.hiddenPx)
    }

    @Test
    fun settlingGoesToTheNearerEnd() {
        val s = state()
        s.onContentScrolled(-99f)
        assertEquals(0f, s.settleTarget(), "less than half hidden: back to shown")
        s.onContentScrolled(-2f)
        assertEquals(200f, s.settleTarget(), "more than half hidden: all the way")
    }

    @Test
    fun showBringsItBackAtOnce() {
        val s = state()
        s.onContentScrolled(-200f)
        s.show()
        assertEquals(0f, s.hiddenPx)
    }

    @Test
    fun beforeTheFirstMeasureNothingIsHiddenAndTheBarCountsAsShown() {
        val s = BottomBarScrollState()
        s.onContentScrolled(-100f)
        assertEquals(0f, s.hiddenPx, "no height yet: there is nothing to hide")
        assertFalse(s.isHidden)
    }

    @Test
    fun aBarThatShrinksAfterTheFontChangeKeepsTheHiddenPartInsideItsHeight() {
        val s = state(200f)
        s.onContentScrolled(-180f)
        s.heightPx = 120f
        assertTrue(s.hiddenPx <= 120f)
        assertTrue(s.visiblePx >= 0f)
    }

    @Test
    fun theConnectionFollowsWhatTheListReallyConsumed() {
        val s = state()
        val connection = BottomBarScrollConnection(s) { true }
        connection.onPostScroll(consumed = Offset(0f, -80f), available = Offset(0f, -500f), source = NestedScrollSource.UserInput)
        assertEquals(80f, s.hiddenPx, "what the list did not take (a list at its end) never moves the bar")
        connection.onPostScroll(consumed = Offset(0f, 0f), available = Offset(0f, -500f), source = NestedScrollSource.UserInput)
        assertEquals(80f, s.hiddenPx)
        connection.onPostScroll(consumed = Offset(0f, 30f), available = Offset.Zero, source = NestedScrollSource.SideEffect)
        assertEquals(50f, s.hiddenPx, "a fling is reported as a side effect and counts too")
    }

    @Test
    fun aSidewaysScrollNeverMovesTheBar() {
        val s = state()
        val connection = BottomBarScrollConnection(s) { true }
        connection.onPostScroll(consumed = Offset(-120f, 0f), available = Offset.Zero, source = NestedScrollSource.UserInput)
        assertEquals(0f, s.hiddenPx)
    }

    @Test
    fun withAnimationsOffTheBarSettlesAtOnceWhenTheFingerLifts() = runBlocking {
        val s = state()
        val connection = BottomBarScrollConnection(s) { true }
        s.onContentScrolled(-130f)
        connection.onPostFling(Velocity.Zero, Velocity.Zero)
        assertEquals(200f, s.hiddenPx, "more than half hidden: all the way, with no animation")
        s.onContentScrolled(+130f)
        connection.onPostFling(Velocity.Zero, Velocity.Zero)
        assertEquals(0f, s.hiddenPx, "less than half hidden: back to shown")
    }

    @Test
    fun aScrollUpTheListCouldNotTakeBringsTheBarBack() {
        val s = state()
        s.onContentScrolled(-200f)
        val connection = BottomBarScrollConnection(s) { true }

        connection.onPostScroll(consumed = Offset.Zero, available = Offset(0f, 120f), source = NestedScrollSource.UserInput)
        assertEquals(0f, s.hiddenPx)
    }

    @Test
    fun aScrollDownTheListCouldNotTakeLeavesTheBarAlone() {
        val s = state()
        s.onContentScrolled(-50f)
        val connection = BottomBarScrollConnection(s) { true }
        connection.onPostScroll(consumed = Offset.Zero, available = Offset(0f, -120f), source = NestedScrollSource.UserInput)
        assertEquals(50f, s.hiddenPx, "the end of a list is no reason to hide the bar further or to show it")
    }

    @Test
    fun theLabelSizeIsTheLargestAtWhichAllLabelsFit() {

        assertEquals(11f, sharedLabelSize(maxSp = 12f, minSp = 8f, stepSp = 0.5f) { size -> size <= 11f })
        assertEquals(12f, sharedLabelSize(maxSp = 12f, minSp = 8f) { true }, "everything fits: the full size")
    }

    @Test
    fun theLabelSizeNeverGoesBelowTheFloor() {
        assertEquals(8f, sharedLabelSize(maxSp = 12f, minSp = 8f) { false })
        assertEquals(8f, sharedLabelSize(maxSp = 8f, minSp = 8f) { false }, "a maximum at the floor is the floor")
    }
}
