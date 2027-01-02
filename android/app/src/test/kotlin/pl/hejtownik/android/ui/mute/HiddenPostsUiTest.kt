package pl.hejtownik.android.ui.mute

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.mute.MuteSettingsState
import pl.hejtownik.designsystem.component.HejtoPostMoreMenu
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class HiddenPostsUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun settings(
        state: MuteSettingsState,
        onUnhide: (String) -> Unit = {},
        onClearHidden: () -> Unit = {},
    ) = compose.setContent {
        HejtownikTheme {
            MuteListContent(
                state = state,
                onAdd = { true },
                onTyping = {},
                onRemove = {},
                onClear = {},
                onBack = {},
                onUnhide = onUnhide,
                onClearHidden = onClearHidden,
            )
        }
    }

    @Test
    fun theCardMenuOffersHidingThePostAndItRunsOnce() {
        var hidden = 0
        compose.setContent { HejtownikTheme { HejtoPostMoreMenu(favorited = false, followed = false, onHide = { hidden++ }) } }
        compose.onNodeWithContentDescription("Więcej opcji wpisu").performClick()
        compose.onNodeWithText("Ukryj ten wpis").performClick()
        assertEquals(1, hidden)
    }

    @Test
    fun theCardMenuHasNoHideEntryWhenTheScreenDoesNotOfferIt() {
        compose.setContent { HejtownikTheme { HejtoPostMoreMenu(favorited = false, followed = false, onFollowToggle = {}) } }
        compose.onNodeWithContentDescription("Więcej opcji wpisu").performClick()
        compose.onNodeWithText("Ukryj ten wpis").assertDoesNotExist()
    }

    @Test
    fun theSettingsListHiddenPostsAndUnhidesOne() {
        val unhidden = mutableListOf<String>()
        settings(MuteSettingsState(hidden = listOf("kot-na-dachu-a1b2", "pies-w-ogrodzie-c3d4")), onUnhide = { unhidden += it })
        compose.onNodeWithText("kot-na-dachu-a1b2").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pokaż znów ukryty wpis: pies-w-ogrodzie-c3d4").performClick()
        assertEquals(listOf("pies-w-ogrodzie-c3d4"), unhidden)
    }

    @Test
    fun clearingTheHiddenPostsAsksFirst() {
        var cleared = 0
        settings(MuteSettingsState(hidden = listOf("kot-na-dachu-a1b2")), onClearHidden = { cleared++ })
        compose.onNodeWithText("Wyczyść ukryte wpisy").performClick()
        assertEquals(0, cleared)
        compose.onNodeWithText("Wyczyść").performClick()
        assertEquals(1, cleared)
    }

    @Test
    fun withNothingHiddenThereIsNoHiddenSection() {
        settings(MuteSettingsState(entries = listOf("kawa")))
        compose.onNodeWithText("Ukryte wpisy").assertDoesNotExist()
    }

    @Test
    fun theNoteSaysTheHidingStaysOnThisPhone() {
        settings(MuteSettingsState())
        compose.onNodeWithText("Ukrycie pojedynczego wpisu", substring = true).assertExists()
    }
}
