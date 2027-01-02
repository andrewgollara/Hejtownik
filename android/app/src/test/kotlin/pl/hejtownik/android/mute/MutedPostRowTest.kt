package pl.hejtownik.android.mute

import android.app.Application
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.ui.feed.MutedPausedRow
import pl.hejtownik.android.ui.feed.MutedPostRow
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MutedPostRowTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    @Test
    fun theRowSaysWhatHidItAndItsButtonIsBigEnoughNamedAndRevealsOnATap() {
        var revealed = 0
        compose.setContent { HejtownikTheme(dynamicColor = false) { MutedPostRow(match = MuteMatch("kawa", isTag = false), onReveal = { revealed++ }) } }
        compose.onNodeWithText("Ukryto wpis (słowo: kawa)").assertExists()
        val button = compose.onNodeWithContentDescription("Pokaż ukryty wpis: kawa")
        button.assertHasClickAction().assertHeightIsAtLeast(48.dp)
        button.performClick()
        assertEquals(1, revealed)
    }

    @Test
    fun aTagRowNamesTheTag() {
        compose.setContent { HejtownikTheme(dynamicColor = false) { MutedPostRow(match = MuteMatch("#herbata", isTag = true), onReveal = {}) } }
        compose.onNodeWithText("Ukryto wpis (tag: #herbata)").assertExists()
    }

    @Test
    fun theContinueButtonIsBigEnough() {
        var continued = 0
        compose.setContent { HejtownikTheme(dynamicColor = false) { MutedPausedRow(onContinue = { continued++ }) } }
        compose.onNodeWithText("Wczytaj dalej").assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, continued)
    }
}
