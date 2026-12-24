package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.settings.AppVersion
import pl.hejtownik.android.settings.EliteSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.SettingsUiState
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QuestReminderRowTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val switch = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)

    private fun show(elite: EliteSettings, actions: SettingsActions = SettingsActions()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            SettingsContent(state = SettingsUiState(local = LocalSettings(elite = elite)), version = AppVersion(name = "0.1.0", code = 1), actions = actions)
        }
    }

    private fun findRow() {
        compose.onNodeWithText("Szukaj w ustawieniach").performTextInput("wyzwa")
    }

    @Test
    fun theRowIsNotThereWhileTheEliteOptionsAreLocked() {
        show(EliteSettings(unlocked = false))
        findRow()
        compose.onNodeWithText("Przypomnienia o wyzwaniach").assertDoesNotExist()
    }

    @Test
    fun unlockedTheSwitchIsOffByDefault() {
        show(EliteSettings(unlocked = true))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Przypomnienia o wyzwaniach"))
        compose.onNodeWithText("Przypomnienia o wyzwaniach").assertExists()
        compose.onNode(switch and hasText("Przypomnienia o wyzwaniach")).assertIsOff()
    }

    @Test
    fun aTapOnTheRowAsksForOnAndNothingMore() {
        val calls = mutableListOf<Boolean>()
        show(EliteSettings(unlocked = true), SettingsActions(onQuestReminders = { calls += it }))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Przypomnienia o wyzwaniach"))
        compose.onNodeWithText("Przypomnienia o wyzwaniach").performClick()
        assertEquals(listOf(true), calls)
    }

    @Test
    fun anOnSwitchReadsAsOn() {
        show(EliteSettings(unlocked = true, questReminders = true))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Przypomnienia o wyzwaniach"))
        compose.onNode(switch and hasText("Przypomnienia o wyzwaniach")).assertIsOn()
    }

    @Test
    fun theConsentTextBehindTheInfoButtonSaysNothingIsStartedOrLikedAndHowOften() {
        show(EliteSettings(unlocked = true))
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Przypomnienia o wyzwaniach"))
        val info = compose.onNodeWithContentDescription("Informacje: Przypomnienia o wyzwaniach")
        info.assertHasClickAction()
        compose.onNode(switch and hasText("Przypomnienia o wyzwaniach")).assertHeightIsAtLeast(48.dp)
        info.performClick()
        val node = compose.onNode(hasText("Niczego nie rozpoczyna i nie daje piorunów", substring = true)).fetchSemanticsNode()
        val text = node.config[SemanticsProperties.Text].joinToString { it.text }
        for (promise in listOf("najwyżej 6 razy na dobę", "nie przy otwartej aplikacji", "Niczego nie rozpoczyna i nie daje piorunów", "to zawsze Twoje dotknięcie")) {
            assertTrue(promise in text, "the consent text must say \"$promise\": $text")
        }
    }
}
