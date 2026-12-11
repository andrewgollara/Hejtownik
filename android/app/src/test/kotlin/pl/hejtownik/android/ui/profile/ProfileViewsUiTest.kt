package pl.hejtownik.android.ui.profile

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.koin.compose.KoinContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import pl.hejtownik.android.detail.guestSession
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.profile.ProfileView
import pl.hejtownik.android.profile.UserCommentsState
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.android.ui.feed.PostListSection
import kotlin.test.AfterTest
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ProfileViewsUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    @AfterTest
    fun tearDown() {
        runCatching { stopKoin() }
    }

    private fun show(content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(dynamicColor = false) { Surface { content() } } }
    }

    @Test
    fun everyViewAndOrderIsAChipWithItsPolishName() {
        show { ProfileViewSwitch(ProfileView.Posts, ProfileOrder.Newest, onViewChange = {}, onOrderChange = {}) }
        for (label in listOf("Wpisy", "Komentowane wpisy", "Polubione wpisy", "Komentarze", "Najnowsze", "Najstarsze")) {
            compose.onNodeWithText(label).assertExists().assertHasClickAction()
        }
        compose.onNodeWithText("Wpisy").assertIsSelected()
        compose.onNodeWithText("Najnowsze").assertIsSelected()
    }

    @Test
    fun theSelectionFollowsTheStateAndTapsReportTheChoice() {
        var view by mutableStateOf(ProfileView.Posts)
        var order by mutableStateOf(ProfileOrder.Newest)
        show { ProfileViewSwitch(view, order, onViewChange = { view = it }, onOrderChange = { order = it }) }

        compose.onNodeWithText("Komentarze").performClick()
        compose.onNodeWithText("Najstarsze").performClick()
        compose.waitForIdle()

        assertEquals(ProfileView.Comments, view)
        assertEquals(ProfileOrder.Oldest, order)
        compose.onNodeWithText("Komentarze").assertIsSelected()
        compose.onNodeWithText("Najstarsze").assertIsSelected()
    }

    @Test
    fun theChipsKeepTheMinimumTouchTarget() {
        show { ProfileViewSwitch(ProfileView.Posts, ProfileOrder.Newest, onViewChange = {}, onOrderChange = {}) }
        val minimum = with(compose.density) { 48.dp.toPx() }
        for (label in listOf("Wpisy", "Komentarze", "Najstarsze")) {
            val bounds = compose.onNodeWithText(label).fetchSemanticsNode().boundsInRoot
            assertTrue(bounds.height >= minimum - 1f, "$label is ${bounds.height} px tall, the minimum is $minimum")
        }
    }

    @Test
    fun theQuoteIsAtLeastTheMinimumTouchTarget() {
        show { ProfileCommentRow(item = previewComment(), onOpen = {}, onLikeToggle = { _, _ -> }, onLinkClick = {}) }
        val minimum = with(compose.density) { 48.dp.toPx() }
        val bounds = compose.onNode(hasContentDescription("Otwórz komentarz we wpisie: Wpis testowy, którego początek widać nad komentarzem")).fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.height >= minimum - 1f, "the quote is ${bounds.height} px tall")
    }

    @Test
    fun theQuoteOfThePostIsOneButtonThatOpensTheComment() {
        var opened = 0
        show { ProfileCommentRow(item = previewComment(), onOpen = { opened++ }, onLikeToggle = { _, _ -> }, onLinkClick = {}) }
        val quote = compose.onNode(hasContentDescription("Otwórz komentarz we wpisie: Wpis testowy, którego początek widać nad komentarzem"))
        quote.assertHasClickAction().performClick()
        assertEquals(1, opened)
        compose.onNodeWithText("Komentarz bezpośrednio pod wpisem").assertExists()
    }

    private fun comments(state: UserCommentsState, onRetry: () -> Unit = {}, onOpen: (String, String) -> Unit = { _, _ -> }) {
        val session = runBlocking { guestSession(Dispatchers.Unconfined) }
        startKoin { modules(module { single { session } }) }
        val actions = PostListActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, onRetry, {}, {})
        val navigation = ContentNavigation(openPost = {}, openPostFromNotification = {}, openProfile = {}, openTag = {}, openComment = onOpen)
        show {
            KoinContext {
                PostListSection(
                    list = state.asListState(),
                    navigation = navigation,
                    actions = actions,
                    rows = {
                        userCommentRows(state, navigation, actions, onLikeToggle = { _, _ -> }, signedIn = false, empty = { Text("Pusto") })
                    },
                )
            }
        }
    }

    @Test
    fun theFirstPageLoadingIsAnnouncedAsLoadingComments() {
        comments(UserCommentsState())
        compose.onNode(hasContentDescription("Wczytywanie komentarzy")).assertExists()
    }

    @Test
    fun noCommentsShowTheEmptyText() {
        comments(UserCommentsState(loadState = FeedLoadState.Empty, endReached = true))
        compose.onNodeWithText("Pusto").assertExists()
    }

    @Test
    fun aFailedFirstPageOffersARetry() {
        var retries = 0
        comments(UserCommentsState(loadState = FeedLoadState.Error(FeedError.Server)), onRetry = { retries++ })
        compose.onNodeWithText("Spróbuj ponownie").assertHasClickAction().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun aTapOnTheQuoteOpensThePostAtThatComment() {
        var opened: Pair<String, String>? = null
        comments(
            UserCommentsState(items = listOf(previewComment()), loadState = FeedLoadState.Content, endReached = true),
            onOpen = { slug, uuid -> opened = slug to uuid },
        )
        compose.onNode(hasContentDescription("Otwórz komentarz we wpisie: Wpis testowy, którego początek widać nad komentarzem")).performClick()
        assertEquals("wpis-testowy" to "c1", opened)
    }

    @Test
    fun aTapOnTheCommentItselfOpensThePostAtThatComment() {
        var opened: Pair<String, String>? = null
        comments(
            UserCommentsState(items = listOf(previewComment()), loadState = FeedLoadState.Content, endReached = true),
            onOpen = { slug, uuid -> opened = slug to uuid },
        )
        compose.onNodeWithText("Komentarz bezpośrednio pod wpisem").performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1000)
        assertEquals("wpis-testowy" to "c1", opened)
    }
}
