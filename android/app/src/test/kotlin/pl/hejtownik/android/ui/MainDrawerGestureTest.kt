package pl.hejtownik.android.ui

import android.app.Application
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.DrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.nav.DrawerCounts
import pl.hejtownik.android.nav.MainDestination
import pl.hejtownik.android.notifications.UnreadBadgeViewModel
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.Account
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MainDrawerGestureTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private lateinit var state: DrawerState
    private lateinit var pager: PagerState
    private var slop = 0f
    private var edgeSwipe by mutableStateOf(true)
    private var guestHeader by mutableStateOf(true)

    @Composable
    private fun Hamburger(modifier: Modifier = Modifier) {
        val scope = rememberCoroutineScope()
        val reduced = LocalReducedMotion.current
        TextButton(onClick = { scope.launch { state.openSmoothly(reduced) } }, modifier = modifier.testTag("hamburger")) { Text("menu") }
    }

    @Composable
    private fun Surface() {
        Box(Modifier.fillMaxSize().testTag("surface")) { Hamburger() }
    }

    private fun setShell(
        reduced: Boolean = false,
        rtl: Boolean = false,
        insets: WindowInsets = WindowInsets(0, 0, 0, 0),
        startPadding: androidx.compose.ui.unit.Dp = 0.dp,
        header: @Composable () -> Unit = { DrawerHeader() },
        content: @Composable () -> Unit = { Surface() },
    ) {
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(
                    LocalReducedMotion provides reduced,
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                ) {
                    state = rememberDrawerState(DrawerValue.Closed)
                    slop = LocalViewConfiguration.current.touchSlop
                    Box(Modifier.fillMaxSize().padding(start = startPadding)) {
                        MainNavigationDrawer(
                            drawerState = state,
                            selected = null,
                            counts = DrawerCounts(),
                            onSelect = {},
                            header = header,
                            edgeSwipe = edgeSwipe,
                            gestureInsets = insets,
                            content = content,
                        )
                    }
                }
            }
        }
    }

    private fun framesAfterClick(): List<Float> {
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("hamburger").performClick()
        val offsets = List(60) {
            compose.mainClock.advanceTimeBy(16)
            state.currentOffset
        }
        assertTrue(!state.isAnimationRunning, "the motion has ended")
        return offsets
    }

    private fun assertOneSmoothMotion(offsets: List<Float>) {
        assertTrue(offsets.zipWithNext().all { (a, b) -> b >= a }, "the drawer only moves out: $offsets")
        assertTrue(offsets.all { it <= 0f }, "the drawer never goes past its open position: $offsets")
        assertEquals(0f, offsets.last(), "the drawer ends fully open")
    }

    private fun TouchInjectionScope.drag(startX: Float, startY: Float, dx: Float, dy: Float, steps: Int = 10, record: MutableList<Float>? = null) {
        down(Offset(startX, startY))
        repeat(steps) {
            moveBy(Offset(dx / steps, dy / steps), delayMillis = 16)
            record?.add(state.currentOffset)
        }
        up()
    }

    private fun dragRecording(startX: Float, startY: Float, dx: Float, dy: Float, steps: Int, up: Boolean = true): List<Float> {
        val node = compose.onNodeWithTag("surface")
        val seen = mutableListOf<Float>()
        node.performTouchInput { down(Offset(startX, startY)) }
        repeat(steps) {
            node.performTouchInput { moveBy(Offset(dx / steps, dy / steps), delayMillis = 16) }
            seen += state.currentOffset
        }
        if (up) node.performTouchInput { up() }
        compose.waitForIdle()
        return seen
    }

    private fun swipe(startX: Float = 20f, startY: Float = 800f, dx: Float = 300f, dy: Float = 0f) {
        compose.onNodeWithTag("surface").performTouchInput { drag(startX, startY, dx, dy) }
        compose.waitForIdle()
    }

    private fun windowWidth(): Float = compose.onNodeWithTag("surface").fetchSemanticsNode().size.width.toFloat()

    @Test
    fun theHamburgerOpensTheDrawerInOneSmoothMotion() {
        setShell()
        assertOneSmoothMotion(framesAfterClick())
    }

    @Test
    fun aSecondTapWhileItOpensDoesNotRestartOrReverseTheMotion() {
        setShell()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("hamburger").performClick()
        val offsets = mutableListOf<Float>()
        repeat(5) { compose.mainClock.advanceTimeBy(16); offsets += state.currentOffset }
        compose.onNodeWithTag("hamburger").performClick()
        repeat(55) { compose.mainClock.advanceTimeBy(16); offsets += state.currentOffset }
        assertOneSmoothMotion(offsets)
    }

    @Test
    fun aHeaderThatChangesWhileTheSheetSlidesInDoesNotDisturbTheMotion() {
        setShell(header = {
            if (guestHeader) DrawerHeader() else Column(Modifier.fillMaxWidth().height(260.dp)) { Text("kasia") }
        })
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("hamburger").performClick()
        val offsets = mutableListOf<Float>()
        repeat(60) {
            compose.mainClock.advanceTimeBy(16)
            if (it == 4) guestHeader = false
            offsets += state.currentOffset
        }
        assertOneSmoothMotion(offsets)
    }

    @Test
    fun theHamburgerInsideTheShellsNavDisplayOpensTheDrawerInOneSmoothMotion() {
        compose.setContent {
            HejtownikTheme {
                state = rememberDrawerState(DrawerValue.Closed)
                val backStack = rememberNavBackStack(MainDestination.Feed, MainDestination.Notifications)
                MainNavigationDrawer(drawerState = state, selected = null, counts = DrawerCounts(), onSelect = {}, edgeSwipe = true) {
                    SharedTransitionLayout(Modifier.fillMaxSize()) {
                        NavDisplay(
                            backStack = backStack,
                            modifier = Modifier.fillMaxSize(),
                            onBack = { backStack.removeLastOrNull() },
                            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                            sharedTransitionScope = this@SharedTransitionLayout,
                            entryProvider = entryProvider {
                                entry<MainDestination.Feed> { Text("feed") }
                                entry<MainDestination.Notifications> {
                                    val behavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
                                    Scaffold(
                                        modifier = Modifier.nestedScroll(behavior.nestedScrollConnection),
                                        topBar = { TopAppBar(title = { Text("tab") }, navigationIcon = { Hamburger() }, scrollBehavior = behavior) },
                                    ) { Box(Modifier.fillMaxSize().padding(it)) { Text("content") } }
                                }
                            },
                        )
                    }
                }
            }
        }
        val offsets = framesAfterClick()
        assertOneSmoothMotion(offsets)
        assertEquals(1, compose.onAllNodesWithText("content").fetchSemanticsNodes().size)
    }

    @Test
    fun theMenusHeaderDoesNotFallBackToTheGuestsWhenThePollRestartsWhileItOpens() {
        val users = FakeUserRepository().apply { account = ApiResult.Ok(Account(username = "kasia", numUnreadNotifications = 2)) }
        val viewer = ViewerStore()
        val dispatcher = UnconfinedTestDispatcher()
        val session = runBlocking { loggedInSession(dispatcher) }
        val badge = UnreadBadgeViewModel(users, session, UnreadNotificationsStore(), viewer)
        var restart by mutableIntStateOf(0)
        setShell(
            header = {
                val account by viewer.account.collectAsState()
                DrawerHeader(state = drawerHeaderState(account, pl.hejtownik.android.settings.BannerSource.Default))
            },
            content = {
                LaunchedEffect(restart) { badge.pollWhileActive() }
                Surface()
            },
        )
        compose.waitForIdle()
        assertTrue(compose.onAllNodesWithText("kasia").fetchSemanticsNodes().isNotEmpty(), "the viewer's own header is up")

        users.meGate = CompletableDeferred()
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("hamburger").performClick()
        repeat(60) {
            compose.mainClock.advanceTimeBy(16)
            if (it == 3) restart++
            assertTrue(compose.onAllNodesWithText("kasia").fetchSemanticsNodes().isNotEmpty(), "the guest's header showed in frame $it")
        }
        users.meGate!!.complete(Unit)
        repeat(10) { compose.mainClock.advanceTimeBy(16) }
        assertTrue(compose.onAllNodesWithText("kasia").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun withAnimationsOffTheHamburgerOpensTheDrawerAtOnce() {
        setShell(reduced = true)
        compose.mainClock.autoAdvance = false
        compose.onNodeWithTag("hamburger").performClick()
        compose.mainClock.advanceTimeBy(16)
        assertEquals(0f, state.currentOffset, "no motion at all")
        assertEquals(DrawerValue.Open, state.currentValue)
    }

    @Test
    fun aSwipeFromTheStartEdgeOpensTheDrawerOnAScreenWithTheHamburger() {
        setShell()
        swipe()
        assertEquals(DrawerValue.Open, state.currentValue)
    }

    @Test
    fun aSwipeFromTheStartEdgeWithAnimationsOffOpensItAtOnce() {
        setShell(reduced = true)
        val seen = dragRecording(20f, 800f, 300f, 0f, steps = 10, up = false)
        assertEquals(0f, seen[2], "open within the first steps, with no motion in between: $seen")
        assertEquals(DrawerValue.Open, state.currentValue)
        compose.onNodeWithTag("surface").performTouchInput { up() }
    }

    @Test
    fun aSwipeFromTheStartEdgeDoesNothingWhereTheHamburgerIsNotShown() {
        edgeSwipe = false
        setShell()
        swipe()
        assertEquals(DrawerValue.Closed, state.currentValue)
    }

    @Test
    fun aSwipeThatStartsAwayFromTheEdgeDoesNotOpenTheDrawer() {
        setShell()
        swipe(startX = 400f)
        assertEquals(DrawerValue.Closed, state.currentValue)
    }

    @Test
    fun aVerticalDragAtTheEdgeIsLeftToTheList() {
        setShell()
        swipe(dx = slop * 3, dy = slop * 10)
        assertEquals(DrawerValue.Closed, state.currentValue, "a drag that is mostly vertical is the list's even when it also drifts inward")
    }

    @Test
    fun aTapOnTheHamburgerInsideTheStripStillOpensIt() {
        setShell()
        compose.onNodeWithTag("surface").performTouchInput {
            down(Offset(20f, 40f))
            up()
        }
        compose.waitForIdle()
        assertEquals(DrawerValue.Open, state.currentValue)
    }

    @Test
    fun theStripBeginsWhereTheSystemsGestureZoneEnds() {
        setShell(insets = WindowInsets(left = 30.dp))
        swipe(startX = 20f)
        assertEquals(DrawerValue.Closed, state.currentValue, "a start below the inset is the system's Back")
        swipe(startX = 200f)
        assertEquals(DrawerValue.Closed, state.currentValue, "past the strip")
        swipe(startX = 100f)
        assertEquals(DrawerValue.Open, state.currentValue)
    }

    @Test
    fun inRightToLeftTheStripIsAtTheRightEdgeAndFollowsTheSameRules() {
        setShell(rtl = true, insets = WindowInsets(right = 30.dp))
        val width = windowWidth()
        swipe(startX = 20f, dx = 300f)
        assertEquals(DrawerValue.Closed, state.currentValue, "the left edge is not the start edge")
        swipe(startX = width - 20f, dx = -300f)
        assertEquals(DrawerValue.Closed, state.currentValue, "inside the system's zone")
        swipe(startX = width - 100f, dx = -300f)
        assertEquals(DrawerValue.Open, state.currentValue)
    }

    @Test
    fun theStripTakesTheTouchBetweenNinetyAndAHundredPercentOfTheSlop() {
        setShell()
        val node = compose.onNodeWithTag("surface")
        node.performTouchInput { down(Offset(20f, 800f)) }
        node.performTouchInput { moveBy(Offset(slop * 0.85f, 0f), delayMillis = 16) }
        assertEquals(DrawerValue.Closed, state.targetValue, "below ninety percent it is still a tap")
        node.performTouchInput { moveBy(Offset(slop * 0.1f, 0f), delayMillis = 16) }
        assertEquals(DrawerValue.Open, state.targetValue, "at ninety-five percent the strip has taken it, before a one-slop detector would start")
        node.performTouchInput { up() }
    }

    @Test
    fun theStripIsMeasuredInTheWindowWhenTheScreenDoesNotStartAtItsLeftEdge() {
        setShell(insets = WindowInsets(left = 60.dp), startPadding = 40.dp)
        swipe(startX = 200f)
        assertEquals(DrawerValue.Closed, state.currentValue, "window x 320 is past the strip even though local x 200 would be inside it")
        swipe(startX = 100f)
        assertEquals(DrawerValue.Open, state.currentValue, "window x 220 is inside the strip")
    }

    @Test
    fun aPagerKeepsItsSwipesAwayFromTheEdgeAndTheEdgeOpensTheDrawerWithoutMovingIt() {
        setShell(content = {
            pager = rememberPagerState { 3 }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize().testTag("surface")) { page -> Text("page $page") }
        })
        compose.onNodeWithTag("surface").performTouchInput { drag(startX = 800f, startY = 800f, dx = -500f, dy = 0f) }
        compose.waitForIdle()
        assertEquals(1, pager.currentPage, "a swipe in the middle still turns the page")
        assertEquals(DrawerValue.Closed, state.currentValue)

        val node = compose.onNodeWithTag("surface")
        node.performTouchInput { down(Offset(20f, 800f)) }
        repeat(3) { node.performTouchInput { moveBy(Offset(slop * 0.5f, 0f), delayMillis = 16) } }
        assertEquals(DrawerValue.Open, state.targetValue, "the menu is on its way")
        assertEquals(0f, pager.currentPageOffsetFraction, "the page under the strip never moved")
        repeat(60) {
            node.performTouchInput { moveBy(Offset(20f, 0f), delayMillis = 16) }
            assertEquals(0f, pager.currentPageOffsetFraction, "nor while the finger kept going")
        }
        node.performTouchInput { up() }
        compose.waitForIdle()
        assertEquals(DrawerValue.Open, state.currentValue)
        assertEquals(1, pager.currentPage, "more than half a page of drag did not turn it back")
        assertEquals(0f, pager.currentPageOffsetFraction)
    }

    @Test
    fun whatIsUnderTheStripSeesNothingOfADragThatContinuesSlowlyAfterTheMenuOpened() {
        var unconsumedDx = 0f
        setShell(content = {
            Box(
                Modifier.fillMaxSize().testTag("surface").pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.isConsumed) unconsumedDx += change.position.x - change.previousPosition.x
                            if (!change.pressed) break
                        }
                    }
                },
            ) { Hamburger() }
        })
        val offsets = dragRecording(20f, 800f, 600f, 0f, steps = 60)
        assertEquals(DrawerValue.Open, state.currentValue)
        assertTrue(unconsumedDx <= slop, "the child saw only the first half slop before the strip took the touch: $unconsumedDx of $slop")
        assertTrue(offsets.zipWithNext().all { (a, b) -> b >= a }, "the menu only moved out: $offsets")
    }

    @Test
    fun theEdgeSwipeStopsWhenTheScreenLosesTheHamburgerMidGestureAndWorksAgainAfterwards() {
        setShell()
        compose.onNodeWithTag("surface").performTouchInput {
            down(Offset(20f, 800f))
            moveBy(Offset(slop * 0.3f, 0f), delayMillis = 16)
        }
        edgeSwipe = false
        compose.waitForIdle()
        compose.onNodeWithTag("surface").performTouchInput {
            moveBy(Offset(300f, 0f), delayMillis = 16)
            up()
        }
        compose.waitForIdle()
        assertEquals(DrawerValue.Closed, state.currentValue)
        edgeSwipe = true
        compose.waitForIdle()
        swipe()
        assertEquals(DrawerValue.Open, state.currentValue)
    }

    @Test
    fun anOpenDrawerClosesWithASwipeToTheLeft() {
        setShell()
        swipe()
        assertEquals(DrawerValue.Open, state.currentValue)
        compose.onNodeWithTag("surface").performTouchInput { drag(900f, 800f, -700f, 0f) }
        compose.waitForIdle()
        assertEquals(DrawerValue.Closed, state.currentValue)
    }

    @Test
    fun aCloseDragThatCrossesTheThresholdAndReversesIsStillFollowedByTheFinger() {
        setShell()
        swipe()
        assertEquals(DrawerValue.Open, state.currentValue)
        val node = compose.onNodeWithTag("surface")
        val seen = mutableListOf<Float>()
        node.performTouchInput { down(Offset(900f, 800f)) }
        repeat(12) { node.performTouchInput { moveBy(Offset(-60f, 0f), delayMillis = 16) }; seen += state.currentOffset }
        repeat(12) { node.performTouchInput { moveBy(Offset(60f, 0f), delayMillis = 16) }; seen += state.currentOffset }
        node.performTouchInput { up() }
        compose.waitForIdle()
        val deepest = seen.take(12).min()
        assertTrue(deepest < -540f, "the sheet was pulled past the halfway point: $seen")
        assertTrue(seen.drop(12).zipWithNext().all { (a, b) -> b >= a }, "and then followed the finger back: $seen")
        assertTrue(seen.last() > deepest + 400f, "back out again: $seen")
        assertEquals(DrawerValue.Open, state.currentValue)
    }
}
