package pl.hejtownik.android.ui.search

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.feed.FeedLoadState
import pl.hejtownik.android.nav.ContentNavigation
import pl.hejtownik.android.search.CommunityResultUi
import pl.hejtownik.android.search.ResultListState
import pl.hejtownik.android.search.SearchTab
import pl.hejtownik.android.search.SearchUiState
import pl.hejtownik.android.search.TagResultUi
import pl.hejtownik.android.ui.feed.PostListActions
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w320dp-h640dp-xxhdpi")
class SearchTabsContentTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val noActions = PostListActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {})

    private val communities = ResultListState(
        items = listOf(
            CommunityResultUi("hydepark", "Hyde Park", null, 5762, "Rozmowy"),
            CommunityResultUi("memy", "Memy", null, 1, null),
        ),
        loadState = FeedLoadState.Content,
        endReached = true,
    )

    private val tags = ResultListState(
        items = listOf(TagResultUi("koty", 1200), TagResultUi("kotki", 3)),
        loadState = FeedLoadState.Content,
        endReached = true,
    )

    private fun show(state: SearchUiState, selectedTab: (SearchTab) -> Unit = {}, navigation: ContentNavigation = ContentNavigation.None) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            SearchContent(state = state, navigation = navigation, onSelectTab = selectedTab, postActions = noActions)
        }
    }

    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    @Test
    fun fourTabsAreOnTheStripAndTheOpenOneIsSelected() {
        show(SearchUiState(tab = SearchTab.Tags))
        for (label in listOf("Wpisy", "Użytkownicy", "Społeczności", "Tagi")) compose.onNodeWithText(label).assert(isTab)
        compose.onNodeWithText("Tagi").assertIsSelected()
    }

    @Test
    fun aTapOnATabAsksForIt() {
        val asked = mutableListOf<SearchTab>()
        show(SearchUiState(), selectedTab = { asked += it })
        compose.onNodeWithText("Społeczności").performScrollTo().performClick()
        compose.onNodeWithText("Tagi").performScrollTo().performClick()
        assertEquals(listOf(SearchTab.Communities, SearchTab.Tags), asked)
    }

    @Test
    fun aCommunityRowShowsNameMembersAndCategoryAndOpensTheCommunity() {
        val opened = mutableListOf<String>()
        show(
            SearchUiState(query = "hy", tab = SearchTab.Communities, communities = communities),
            navigation = ContentNavigation(openPost = {}, openPostFromNotification = {}, openProfile = {}, openTag = {}, openCommunity = { opened += it }),
        )
        compose.onNodeWithText("Hyde Park").assertHeightIsAtLeast(0.dp)
        compose.onNodeWithText("5,7 tys. członków · Rozmowy").assertExists()
        compose.onNodeWithText("1 członek").assertExists()
        compose.onNode(hasClickAction() and hasText("Hyde Park", substring = true)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("hydepark"), opened)
    }

    @Test
    fun aTagRowShowsTheHashAndThePostCountAndOpensTheTag() {
        val opened = mutableListOf<String>()
        show(
            SearchUiState(query = "ko", tab = SearchTab.Tags, tags = tags),
            navigation = ContentNavigation(openPost = {}, openPostFromNotification = {}, openProfile = {}, openTag = { opened += it }),
        )
        compose.onNodeWithText("#kotki").assertExists()
        compose.onNodeWithText("3 wpisy").assertExists()
        compose.onNode(hasClickAction() and hasText("#koty", substring = true)).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("koty"), opened)
    }

    @Test
    fun noRowHasAJoinOrFollowButton() {
        show(SearchUiState(query = "ko", tab = SearchTab.Communities, communities = communities))
        compose.onAllNodesWithText("Dołącz").assertCountEquals(0)
        compose.onAllNodesWithText("Obserwuj").assertCountEquals(0)
    }

    @Test
    fun aQueryOfOneCharacterSaysTwoAreNeededOnTheNewTabs() {
        show(SearchUiState(query = "k", tab = SearchTab.Communities))
        compose.onNodeWithText("Wpisz co najmniej 2 znaki").assertExists()
        compose.onNodeWithText("Społeczności szukamy od dwóch znaków. Użytkowników znajdziesz już po jednym.").assertExists()
    }

    @Test
    fun noResultsSaysSoPerTab() {
        show(SearchUiState(query = "zzz", tab = SearchTab.Tags, tags = ResultListState(loadState = FeedLoadState.Empty)))
        compose.onNodeWithText("Brak tagów").assertExists()
    }
}
