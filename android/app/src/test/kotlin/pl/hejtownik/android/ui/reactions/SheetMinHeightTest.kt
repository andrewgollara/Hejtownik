package pl.hejtownik.android.ui.reactions

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.hejtoSheetMinHeight
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SheetMinHeightTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun heightOf(content: Int): Float {
        compose.setContent {
            Box(Modifier.height(500.dp), contentAlignment = Alignment.TopStart) {
                Box(Modifier.testTag("sheet").wrapContentHeight().hejtoSheetMinHeight(0.6f)) { Box(Modifier.height(content.dp)) { Text("x") } }
            }
        }
        compose.waitForIdle()
        return compose.onNodeWithTag("sheet").getUnclippedBoundsInRoot().height.value
    }

    @Test
    fun shortContentStartsAtTheFraction() = assertEquals(300f, heightOf(content = 40), 0.5f)

    @Test
    fun tallContentGrowsPastTheFloor() = assertEquals(400f, heightOf(content = 400), 0.5f)
}
