package pl.hejtownik.android.ui.profile

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import org.junit.Test
import org.robolectric.annotation.Config
import pl.hejtownik.android.profile.ProfileView
import pl.hejtownik.core.repo.ProfileOrder
import kotlin.test.assertEquals

@Config(application = Application::class, qualifiers = "w411dp-h2000dp-xxhdpi")
class ProfilePullUiTest : ProfileUiFixture() {

    private fun pullOverTheList() = dragDown(fromY = controlsBottom() + 150f, byPx = 1500f)

    private fun dragOverTheHeader() = dragDown(fromY = 300f, byPx = 1500f)

    @Test
    fun aPullOverTheCommentsRefreshesThem() {
        show()
        pullOverTheList()
        assertEquals(1, refreshes)
    }

    @Test
    fun aPullOverThePostsRefreshesThem() {
        state = stateOf(ProfileView.Posts, ProfileOrder.Newest, loaded = false)
        show()
        pullOverTheList()
        assertEquals(1, refreshes)
    }

    @Test
    fun aDragOverTheHeaderRefreshesNothingInTheCommentsView() {
        show()
        dragOverTheHeader()
        assertEquals(0, refreshes)
    }

    @Test
    fun aDragOverTheHeaderRefreshesNothingInAPostsView() {
        state = stateOf(ProfileView.Posts, ProfileOrder.Newest, loaded = false)
        show()
        dragOverTheHeader()
        assertEquals(0, refreshes)
    }

    @Test
    fun aShortPullBelowTheThresholdRefreshesNothing() {
        show()
        dragDown(fromY = controlsBottom() + 150f, byPx = 60f)
        assertEquals(0, refreshes)
    }

    @Test
    fun aPullThatWasNotFollowedByARefreshStateLeavesTheNextOneWorking() {
        show()
        pullOverTheList()
        pullOverTheList()
        assertEquals(2, refreshes)
    }

    @Test
    fun takingAPullBackShrinksThePullAndDoesNotCollapseTheHeader() {
        show()
        val startY = controlsBottom() + 150f
        val top = controlsTop()
        compose.onRoot().performTouchInput { down(Offset(center.x, startY)) }
        compose.onRoot().performTouchInput { moveTo(Offset(center.x, startY + 200f)) }
        compose.waitForIdle()
        compose.onRoot().performTouchInput { moveTo(Offset(center.x, startY + 100f)) }
        compose.waitForIdle()

        assertEquals(top, controlsTop(), "while the finger is still down")

        compose.onRoot().performTouchInput {
            advanceEventTime(500)
            up()
        }
        compose.waitForIdle()
        assertEquals(top, controlsTop(), "after the finger came up")
        assertEquals(0, refreshes)
    }
}
