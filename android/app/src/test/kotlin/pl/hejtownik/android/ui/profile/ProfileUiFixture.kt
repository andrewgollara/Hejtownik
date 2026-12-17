package pl.hejtownik.android.ui.profile

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.compose.KoinContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.profile.ProfileHeaderState
import pl.hejtownik.android.profile.ProfileUiState
import pl.hejtownik.android.profile.ProfileView
import pl.hejtownik.android.profile.UserCommentsState
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.AfterTest

@RunWith(RobolectricTestRunner::class)
abstract class ProfileUiFixture {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    protected val compose: ComposeContentTestRule get() = rules.compose

    @AfterTest
    fun tearDown() {
        runCatching { stopKoin() }
    }

    protected var state by mutableStateOf(stateOf(ProfileView.Comments, ProfileOrder.Newest))
    protected var refreshes = 0
    protected var reloadsAtOnce = false

    protected fun stateOf(view: ProfileView, order: ProfileOrder, loaded: Boolean = true) = ProfileUiState(
        isOwn = false,
        header = ProfileHeaderState.Content(previewProfile()),
        view = view,
        order = order,
        comments = if (loaded) {
            UserCommentsState(
                items = List(40) { index ->
                    val base = previewComment()
                    base.copy(comment = base.comment.copy(id = "c$index", contentMarkdown = "Komentarz numer $index"))
                },
                loadState = FeedLoadState.Content,
                endReached = true,
            )
        } else {
            UserCommentsState()
        },
    )

    protected var fontScale = 1f

    private fun startKoinWithGuest() {
        val session = runBlocking { guestSession(Dispatchers.Unconfined) }
        startKoin { modules(module { single { session } }) }
    }

    @Composable
    private fun TheProfile() {
        val views = ProfileViewActions(
            onViewChange = { state = stateOf(it, state.order, loaded = reloadsAtOnce) },
            onOrderChange = { state = stateOf(state.view, it, loaded = reloadsAtOnce) },
        )
        val actions = PostListActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, { refreshes++ }, {}, {}, {})
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            HejtownikTheme(dynamicColor = false) {
                Surface {
                    KoinContext {
                        ProfileContent(
                            state = state,
                            navigation = ContentNavigation.None,
                            actions = actions,
                            onFollowToggle = {},
                            onBlockToggle = {},
                            onBack = {},
                            views = views,
                        )
                    }
                }
            }
        }
    }

    protected fun show() {
        startKoinWithGuest()
        compose.setContent { TheProfile() }
    }

    protected fun showRestorable(): StateRestorationTester {
        startKoinWithGuest()
        return StateRestorationTester(compose).also { it.setContent { TheProfile() } }
    }

    protected fun headerIsOnScreen(): Boolean = runCatching { compose.onNodeWithText("kasia_k").assertIsDisplayed() }.isSuccess

    protected fun controlsTop(): Float = compose.onNodeWithText("Najnowsze").fetchSemanticsNode().boundsInRoot.top

    protected fun controlsBottom(): Float = compose.onNodeWithText("Najnowsze").fetchSemanticsNode().boundsInRoot.bottom

    protected fun collapseHeader() {
        repeat(4) {
            compose.onRoot().performTouchInput { swipeUp(startY = height * 0.9f, endY = height * 0.1f, durationMillis = 300) }
            compose.waitForIdle()
        }
    }

    protected fun dragDown(fromY: Float, byPx: Float) {
        compose.onRoot().performTouchInput { swipeDown(startY = fromY, endY = fromY + byPx, durationMillis = 400) }
        compose.waitForIdle()
    }

    protected fun dragUp(fromY: Float, byPx: Float) {
        compose.onRoot().performTouchInput { swipeUp(startY = fromY, endY = fromY - byPx, durationMillis = 400) }
        compose.waitForIdle()
    }
}
