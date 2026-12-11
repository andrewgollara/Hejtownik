package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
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
import pl.hejtownik.android.profile.ProfileView
import pl.hejtownik.android.ui.profile.ProfileCommentRow
import pl.hejtownik.android.ui.profile.ProfileViewSwitch
import pl.hejtownik.android.ui.profile.previewComment
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ProfileViewsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(mode: ThemeMode, name: String, content: @Composable () -> Unit) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { content() } } }
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Composable
    private fun SwitchAndRow() {
        Column(Modifier.padding(vertical = HejtoSpacing.m)) {
            ProfileViewSwitch(view = ProfileView.Comments, order = ProfileOrder.Oldest, onViewChange = {}, onOrderChange = {})
            ProfileCommentRow(item = previewComment(), onOpen = {}, onLikeToggle = { _, _ -> }, onLinkClick = {}, modifier = Modifier.padding(top = HejtoSpacing.m))
        }
    }

    @Test
    fun profileViewsLight() = capture(ThemeMode.Light, "profile-views") { SwitchAndRow() }

    @Test
    fun profileViewsDark() = capture(ThemeMode.Dark, "profile-views") { SwitchAndRow() }
}
