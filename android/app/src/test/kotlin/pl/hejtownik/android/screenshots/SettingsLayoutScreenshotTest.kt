package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.settings.AccountPanel
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MessagingPanel
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.ui.settings.SettingsActions
import pl.hejtownik.android.ui.settings.SettingsContent
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h6500dp-xhdpi")
class SettingsLayoutScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val member = SettingsUiState(
        local = LocalSettings(elite = EliteSettings(unlocked = true), hejtoTinder = true),
        accountName = "kasia",
        account = AccountPanel.Ready(AccountSettings(showNsfw = true)),
        passwordStored = true,
        messaging = MessagingPanel(bubblesAvailable = true),
    )

    private fun capture(name: String, mode: ThemeMode, fontScale: Float, unfold: List<String>) {
        compose.setContent {
            val phone = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(phone.density, fontScale)) {
                KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
                    HejtownikTheme(themeMode = mode, dynamicColor = false) {
                        Surface { SettingsContent(state = member, version = AppVersion(name = "0.6.1", code = 61), actions = SettingsActions(), routeRows = true) }
                    }
                }
            }
        }
        for (title in unfold) compose.onNode(hasText(title) and hasClickAction()).performClick()
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("settings-layout-$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Test
    fun normalFontLight() = capture("1x", ThemeMode.Light, 1f, listOf("Prywatność i śledzenie", "O aplikacji"))

    @Test
    @Config(qualifiers = "w411dp-h12500dp-xhdpi")
    fun doubleFontLight() = capture("2x", ThemeMode.Light, 2f, listOf("Prywatność i śledzenie"))
}
