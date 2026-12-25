package pl.hejtownik.android.stats

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.android.settings.StatsPanel
import pl.hejtownik.android.ui.settings.SettingsActions
import pl.hejtownik.android.ui.settings.SettingsContent
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class HejtoStatsSettingTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    private fun member(enabled: Boolean) = SettingsUiState(accountName = "kasia", account = AccountPanel.Ready(AccountSettings()), stats = StatsPanel(enabled))

    private fun show(state: SettingsUiState, actions: SettingsActions = SettingsActions()) = compose.setContent {
        KoinApplication(application = { modules(module { single { ViewerStore() } }) }) {
            HejtownikTheme(dynamicColor = false) { SettingsContent(state = state, version = AppVersion(name = "0.1.0", code = 1), actions = actions) }
        }
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test
    fun theSwitchIsOffByDefaultAndSaysWhatItIsFor() {
        show(member(enabled = false))
        scrollTo("Włącz HejtoStats")
        compose.onNode(switch and hasText("Włącz HejtoStats")).assertIsOff()
    }

    @Test
    fun turningItOnOnlyOpensTheConsentAndNothingIsSwitchedBeforeTheConfirmation() {
        var enabled = 0
        show(member(enabled = false), SettingsActions(onStatsEnable = { enabled++ }))
        scrollTo("Włącz HejtoStats")
        compose.onNodeWithText("Włącz HejtoStats").performClick()
        compose.onNodeWithText("Włączyć HejtoStats?").assertExists()
        assertEquals(0, enabled)
        compose.onNodeWithText("Włączam").performClick()
        assertEquals(1, enabled)
        compose.onNodeWithText("Włączyć HejtoStats?").assertDoesNotExist()
    }

    @Test
    fun cancellingTheConsentSwitchesNothingOn() {
        var enabled = 0
        show(member(enabled = false), SettingsActions(onStatsEnable = { enabled++ }))
        scrollTo("Włącz HejtoStats")
        compose.onNodeWithText("Włącz HejtoStats").performClick()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(0, enabled)
    }

    @Test
    fun theConsentTextSaysWhatIsReadHowOftenAndThatTheUserNameIsInThePath() {
        show(member(enabled = false))
        scrollTo("Włącz HejtoStats")
        compose.onNodeWithText("Włącz HejtoStats").performClick()
        val text = compose.onNode(hasText("hejtostats.pl", substring = true) and hasText("pamięcią podręczną na 5 minut", substring = true))
        text.assertExists()
        for (promise in listOf("zwykłymi zapytaniami GET", "Nic tam nie wysyła", "nazwa użytkownika", "/stats/user/nazwa", "nigdy w tle", "kopii zapasowej")) {
            compose.onNode(hasText(promise, substring = true, ignoreCase = true)).assertExists("the consent says: $promise")
        }
    }

    @Test
    fun turningItOffNeedsNoQuestionAndIsImmediate() {
        var disabled = 0
        show(member(enabled = true), SettingsActions(onStatsDisable = { disabled++ }))
        scrollTo("Włącz HejtoStats")
        compose.onNode(switch and hasText("Włącz HejtoStats")).assertIsOn()
        compose.onNodeWithText("Wyłączenie czyści pamięć stron").assertExists()
        compose.onNodeWithText("Włącz HejtoStats").performClick()
        assertEquals(1, disabled)
    }

    @Test
    fun aGuestHasNoHejtoStatsGroup() {
        show(SettingsUiState())
        compose.onNodeWithText("Włącz HejtoStats").assertDoesNotExist()
    }
}
