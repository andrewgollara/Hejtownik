package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.community.CommunitiesHubState
import pl.hejtownik.android.community.CommunitiesTab
import pl.hejtownik.android.community.CommunityListState
import pl.hejtownik.android.community.CommunityRowUi
import pl.hejtownik.android.ui.community.CommunitiesHubContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommunitiesScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, mode: ThemeMode, content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(content = content) } }
        compose.waitForIdle()
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    private val rows = listOf(
        CommunityRowUi("hydepark", "Hyde Park", "Rozmowy o wszystkim i o niczym.", null, 5762, 262907, true),
        CommunityRowUi("heheszki", "Heheszki", "Humor, który się nie starzeje, i żarty, które się starzeją, ale i tak śmieszą.", null, 1486, 33730, false),
        CommunityRowUi("memy", "Memy", null, null, 6660, 24131, true),
        CommunityRowUi("sport", "Sport", "Wyniki, transfery i dyskusje.", null, 201, 8713, false),
    )

    private val listState = CommunitiesHubState(tab = CommunitiesTab.All, loggedIn = true, all = CommunityListState(rows = rows, loading = false))

    @Composable
    private fun Hub(state: CommunitiesHubState) {
        CommunitiesHubContent(
            state = state,
            onQuery = {},
            onTab = {},
            onSort = {},
            onLoadMore = {},
            onRetry = {},
            onReload = {},
            onOpenCommunity = {},
            onRequireLogin = {},
        )
    }

    @Test
    fun hubListLight() = capture("communities-hub", ThemeMode.Light) { Hub(listState) }

    @Test
    fun hubListDark() = capture("communities-hub", ThemeMode.Dark) { Hub(listState) }

    @Test
    fun hubGuestMineLight() = capture("communities-hub-guest-mine", ThemeMode.Light) { Hub(listState.copy(tab = CommunitiesTab.Mine, loggedIn = false)) }
}
