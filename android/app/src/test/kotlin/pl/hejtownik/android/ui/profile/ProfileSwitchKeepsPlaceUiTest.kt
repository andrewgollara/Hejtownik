package pl.hejtownik.android.ui.profile

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import org.junit.Test
import org.robolectric.annotation.Config
import pl.hejtownik.android.profile.ProfileView
import pl.hejtownik.core.repo.ProfileOrder
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ProfileSwitchKeepsPlaceUiTest : ProfileUiFixture() {

    @Test
    fun changingTheOrderWhileReadingTheListKeepsTheHeaderAwayAndStartsTheListOver() {
        reloadsAtOnce = true
        show()
        collapseHeader()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(25)
        compose.onNodeWithText("Komentarz numer 25").assertIsDisplayed()

        compose.onNodeWithText("Najstarsze").assertIsDisplayed().performClick()
        compose.waitForIdle()

        assertEquals(ProfileOrder.Oldest, state.order)
        assertEquals(false, headerIsOnScreen(), "the header is back on screen after the order changed")
        compose.onNodeWithText("Komentarz numer 0").assertIsDisplayed()
    }

    @Test
    fun changingTheViewWhileReadingTheListKeepsTheHeaderAway() {
        show()
        collapseHeader()

        compose.onNodeWithText("Polubione wpisy").assertIsDisplayed().performClick()
        compose.waitForIdle()

        assertEquals(ProfileView.LikedPosts, state.view)
        assertEquals(false, headerIsOnScreen(), "the header is back on screen after the view changed")
        compose.onNodeWithText("Polubione wpisy").assertIsDisplayed()
    }

    @Test
    fun theListWhileItReloadsDoesNotPullTheHeaderBack() {
        show()
        collapseHeader()

        compose.onNodeWithText("Najstarsze").performClick()
        compose.waitForIdle()

        assertEquals(false, headerIsOnScreen(), "the header is back on screen while the list reloads")
        compose.onNodeWithText("Najstarsze").assertIsDisplayed()
    }

    @Test
    fun aHeaderHalfwayUpStaysHalfwayWhenTheOrderChanges() {
        show()
        dragUp(fromY = 2200f, byPx = 900f)
        val before = controlsTop()
        assertTrue(before > 0f, "the controls should still be below the top of the screen")

        compose.onNodeWithText("Najstarsze").performClick()
        compose.waitForIdle()

        assertEquals(before, controlsTop())
    }

    @Test
    fun choosingTheChosenOrderChangesNothing() {
        reloadsAtOnce = true
        show()
        collapseHeader()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(25)

        compose.onNodeWithText("Najnowsze").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Komentarz numer 25").assertIsDisplayed()
    }

    @Test
    fun aDragDownFromTheTopOfTheContentRevealsTheHeaderBeforeAnythingRefreshes() {
        show()
        collapseHeader()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.waitForIdle()
        val collapsedTop = controlsTop()

        dragDown(fromY = controlsBottom() + 100f, byPx = 700f)

        assertTrue(controlsTop() > collapsedTop + 400f, "the header did not come back: the controls are at ${controlsTop()} px")
        assertEquals(0, refreshes)
    }

    @Test
    fun theControlsStayPinnedUnderTheCollapsedHeader() {
        show()
        collapseHeader()
        compose.onNodeWithText("Najnowsze").assertIsDisplayed()
        assertEquals(false, headerIsOnScreen())
    }

    @Test
    fun controlsTallerThanAThirdOfTheScreenScrollAwayWithTheHeader() {
        assertEquals(true, pinsControls(controlsHeight = 300, viewportHeight = 900))
        assertEquals(false, pinsControls(controlsHeight = 301, viewportHeight = 900))
    }

    @Test
    fun aCollapsedHeaderIsNotOnScreenAtAll() {
        show()
        collapseHeader()
        compose.onNodeWithText("kasia_k").assertIsNotDisplayed()
    }

    @Test
    fun aDragDownWhileTheListIsScrolledScrollsTheListFirstAndKeepsTheHeaderCollapsed() {
        show()
        collapseHeader()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(15)
        compose.waitForIdle()
        val before = controlsTop()

        dragDown(fromY = controlsBottom() + 200f, byPx = 500f)

        assertEquals(before, controlsTop())
        compose.onNodeWithText("kasia_k").assertIsNotDisplayed()
    }

    @Test
    fun aDragThatStartsOnTheControlsMovesTheHeaderAndNotTheList() {
        show()
        dragUp(fromY = 2200f, byPx = 900f)
        val firstComment = compose.onNodeWithText("Komentarz numer 0")
        val gap = firstComment.fetchSemanticsNode().boundsInRoot.top - controlsBottom()
        val top = controlsTop()

        dragUp(fromY = controlsTop() + 40f, byPx = 300f)

        assertTrue(controlsTop() < top - 200f, "the header did not follow the drag")
        assertEquals(gap, firstComment.fetchSemanticsNode().boundsInRoot.top - controlsBottom())
    }

    @Test
    fun theHeaderStaysCollapsedAfterTheSavedStateIsRestored() {
        val restoration = showRestorable()
        collapseHeader()
        val collapsed = controlsTop()

        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(collapsed, controlsTop())
        compose.onNodeWithText("kasia_k").assertIsNotDisplayed()
    }
}

@Config(application = Application::class, qualifiers = "w891dp-h240dp-xxhdpi")
class ProfileUnpinnedControlsUiTest : ProfileUiFixture() {

    @Test
    fun theControlsScrollAwayWithTheHeaderAndTheListTakesTheScreen() {
        fontScale = 2f
        show()
        repeat(30) { dragUp(fromY = 600f, byPx = 400f) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.waitForIdle()

        compose.onNodeWithText("Najnowsze").assertIsNotDisplayed()
        compose.onNodeWithText("Komentarz numer 0").assertIsDisplayed()
    }
}
