package pl.hejtownik.android.ui.settings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isDialog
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
import pl.hejtownik.android.commandcenter.CommandCenterWidget
import pl.hejtownik.android.commandcenter.WidgetLayout
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h1200dp-xxhdpi")
class WidgetLayoutDialogTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private var layout by mutableStateOf(WidgetLayout())

    private fun show() {
        compose.setContent { HejtownikTheme(dynamicColor = false) { WidgetLayoutDialog(layout, onChange = { layout = it }, onClose = {}) } }
        compose.waitForIdle()
    }

    @Test
    fun aSwitchHidesAWidgetAndTheArrowsMoveIt() {
        show()
        compose.onNodeWithText("Trendy").performClick()
        assertEquals(setOf(CommandCenterWidget.Trends), layout.hidden)
        compose.onNodeWithContentDescription("Gorące wątki: przesuń wyżej").performClick()
        assertEquals(CommandCenterWidget.HotThreads, layout.order[2])
        compose.onNodeWithText("Przywróć domyślne").performClick()
        assertEquals(WidgetLayout(), layout)
    }

    @Test
    fun theFirstCannotGoUpAndTheLastCannotGoDownAndNoControlNeedsALongPress() {
        show()
        compose.onNodeWithContentDescription("Puls: liczniki na górze: przesuń wyżej").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Trendy: przesuń niżej").assertIsNotEnabled()
        val longPress = compose.onAllNodes(SemanticsMatcher("long click") { SemanticsActions.OnLongClick in it.config }, useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(longPress.isEmpty())
    }

    @Test
    fun everyControlIsAtLeast48dpTall() {
        show()
        val small = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes().filter { it.size.height < 48 * 3 }
        assertTrue(small.isEmpty(), "controls under 48 dp: ${small.map { it.config.getOrNull(SemanticsProperties.Text)?.joinToString { t -> t.text } }}")
        assertTrue(compose.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty())
    }
}
