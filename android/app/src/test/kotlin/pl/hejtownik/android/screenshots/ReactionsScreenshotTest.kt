package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.reactions.ReactionsUiState
import pl.hejtownik.android.search.UserResultUi
import pl.hejtownik.android.ui.reactions.ReactionsContent
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ReactionsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun user(name: String) = UserResultUi(name, null, "Tytan", "#fd7401", false, false, false, null, 0)

    private fun capture(name: String, mode: ThemeMode, state: ReactionsUiState) {
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) {
                Surface(color = HejtoSheetDefaults.containerColor) {
                    Box(Modifier.fillMaxWidth().height((891 * HejtoSheetDefaults.ListHeightFraction).dp)) {
                        ReactionsContent(state, onOpenUser = {}, onRetry = {}, onLoadNext = {}, onClose = {}, modifier = Modifier.fillMaxHeight())
                    }
                }
            }
        }
        compose.waitForIdle()
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    private val few = ReactionsUiState(loading = false, users = listOf(user("ala"), user("ola"), user("kot_filemon")), total = 3, endReached = true)

    @Test
    fun loadingLight() = capture("reactions-loading", ThemeMode.Light, ReactionsUiState())

    @Test
    fun shortListLight() = capture("reactions-short", ThemeMode.Light, few)

    @Test
    fun shortListDark() = capture("reactions-short", ThemeMode.Dark, few)
}
