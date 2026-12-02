package pl.hejtownik.android.nav

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals

class NavMotionTest {

    @Test
    fun switchingTabsFadesThroughInBothDirections() {
        assertEquals(NavMotion.FadeThrough, NavMotions.forPush(MainDestination.Feed, MainDestination.Notifications))
        assertEquals(NavMotion.FadeThrough, NavMotions.forPop(MainDestination.Notifications, MainDestination.Feed))
    }

    @Test
    fun aPostOpenedFromACardGrowsFromTheCardAndShrinksBackIntoIt() {
        for (below in listOf(MainDestination.Feed, MainDestination.Profile, UserProfile("a"), TagPage("t"), SavedPosts, SearchPage)) {
            assertEquals(NavMotion.Hero, NavMotions.forPush(below, PostDetail("p")), "push from $below")
            assertEquals(NavMotion.Hero, NavMotions.forPop(PostDetail("p"), below), "pop to $below")
        }
    }

    @Test
    fun aPostWithoutACardToGrowFromGrowsFromTheTap() {
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(MainDestination.Notifications, PostDetail("p")))
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(PostDetail("q"), PostDetail("p")), "a link inside a post")
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(MainDestination.Feed, PostDetail("p", fromNotification = true)))
        assertEquals(NavMotion.OriginScale, NavMotions.forPop(PostDetail("p"), MainDestination.Notifications))
    }

    @Test
    fun aProfileAndOtherScreensGrowFromTheTap() {
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(MainDestination.Feed, UserProfile("a")))
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(PostDetail("p"), UserProfile("a")))
        assertEquals(NavMotion.OriginScale, NavMotions.forPop(UserProfile("a"), MainDestination.Feed))
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(MainDestination.Profile, Settings))
        assertEquals(NavMotion.OriginScale, NavMotions.forPush(MainDestination.Feed, LoreGuide()))
    }

    @Test
    fun anEmptyOtherSideFades() {
        assertEquals(NavMotion.FadeThrough, NavMotions.forPush(null, PostDetail("p")))
        assertEquals(NavMotion.FadeThrough, NavMotions.forPop(UserProfile("a"), null))
    }

    @Test
    fun aPushedScreenRemembersWhereItWasTappedAndAnsweringTheBackArrowDoesNotMoveIt() {
        val origins = TapOrigins()
        val box = IntSize(1000, 2000)
        origins.onPress(Offset(250f, 500f), box, uptimeMillis = 10_000)
        val profile = UserProfile("a")
        origins.record(profile, uptimeMillis = 10_050)
        assertEquals(TransformOrigin(0.25f, 0.25f), origins.originOf(profile))

        origins.onPress(Offset(40f, 80f), box, uptimeMillis = 14_000)
        assertEquals(TransformOrigin(0.25f, 0.25f), origins.originOf(profile))
    }

    @Test
    fun aScreenPushedLongAfterTheLastTapGrowsFromTheCentre() {
        val origins = TapOrigins()
        origins.onPress(Offset(0f, 0f), IntSize(100, 100), uptimeMillis = 1_000)
        origins.record(Settings, uptimeMillis = 1_000 + TapOrigins.FreshMillis + 1)
        assertEquals(TransformOrigin.Center, origins.originOf(Settings))
        assertEquals(TransformOrigin.Center, origins.originOf(UserProfile("never pushed")))
        assertEquals(TransformOrigin.Center, origins.originOf(null))
    }

    @Test
    fun noTapAtAllAndAnOffScreenPressStayInsideTheScreen() {
        val origins = TapOrigins()
        origins.record(Settings, uptimeMillis = 5)
        assertEquals(TransformOrigin.Center, origins.originOf(Settings))
        origins.onPress(Offset(-30f, 5000f), IntSize(100, 200), uptimeMillis = 10)
        origins.record(Licenses, uptimeMillis = 20)
        assertEquals(TransformOrigin(0f, 1f), origins.originOf(Licenses))
    }

    @Test
    fun retainingDropsTheScreensThatLeftTheStack() {
        val origins = TapOrigins()
        origins.onPress(Offset(10f, 10f), IntSize(100, 100), uptimeMillis = 0)
        origins.record(Settings, uptimeMillis = 1)
        origins.retainOnly(listOf(MainDestination.Feed))
        assertEquals(TransformOrigin.Center, origins.originOf(Settings))
    }
}
