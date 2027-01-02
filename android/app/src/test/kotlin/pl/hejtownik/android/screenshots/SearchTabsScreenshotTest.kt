package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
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
import pl.hejtownik.android.ui.search.SearchContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SearchTabsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, mode: ThemeMode, content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(content = content) } }
        compose.waitForIdle()
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    private val communityState = SearchUiState(
        input = "hyde",
        query = "hyde",
        tab = SearchTab.Communities,
        communities = ResultListState(
            items = listOf(
                CommunityResultUi("hydepark", "Hyde Park", null, 5762, "Rozmowy"),
                CommunityResultUi("hydepark-nsfw", "Hyde Park po godzinach", null, 1486, "Rozmowy"),
                CommunityResultUi("hyde", "Hyde", null, 1, null),
            ),
            loadState = FeedLoadState.Content,
            endReached = true,
        ),
    )

    private val tagState = SearchUiState(
        input = "kot",
        query = "kot",
        tab = SearchTab.Tags,
        tags = ResultListState(
            items = listOf(TagResultUi("koty", 12840), TagResultUi("kotki", 301), TagResultUi("kotlin", 1), TagResultUi("kot", 0)),
            loadState = FeedLoadState.Content,
            endReached = true,
        ),
    )

    @Composable
    private fun Content(state: SearchUiState) {
        SearchContent(
            state = state,
            navigation = ContentNavigation.None,
            onSelectTab = {},
            postActions = PostListActions({ _, _ -> }, { _, _ -> }, { _, _ -> }, {}, {}, {}, {}, {}),
            modifier = Modifier.fillMaxSize(),
        )
    }

    @Test
    fun communitiesLight() = capture("search-communities", ThemeMode.Light) { Content(communityState) }

    @Test
    fun communitiesDark() = capture("search-communities", ThemeMode.Dark) { Content(communityState) }

    @Test
    fun tagsLight() = capture("search-tags", ThemeMode.Light) { Content(tagState) }

    @Test
    fun tagsDark() = capture("search-tags", ThemeMode.Dark) { Content(tagState) }
}
