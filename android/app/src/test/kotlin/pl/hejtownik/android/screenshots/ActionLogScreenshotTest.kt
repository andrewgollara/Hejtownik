package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import pl.hejtownik.android.R
import pl.hejtownik.android.ui.commandcenter.ActionLogEntryRow
import pl.hejtownik.android.ui.commandcenter.ActionLogRowUi
import pl.hejtownik.android.ui.commandcenter.ActionLogSheetContent
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h900dp-xxhdpi")
class ActionLogScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val base = 1_798_800_000_000L
    private val rows = listOf(
        ActionLogRowUi(base - 12 * 60_000L, R.string.action_log_action_deleted, R.string.action_log_target_comment, "3fa9c1d2"),
        ActionLogRowUi(base - 65 * 60_000L, R.string.action_log_action_warning, R.string.action_log_target_user, "b71e04aa"),
        ActionLogRowUi(base - 3 * 3_600_000L, R.string.action_log_action_flagged, R.string.action_log_target_post, "90c2d7e1"),
        ActionLogRowUi(base - 26 * 3_600_000L, R.string.action_log_action_ban, R.string.action_log_target_user, "5d1b88f3"),
        ActionLogRowUi(base - 3 * 86_400_000L, R.string.action_log_action_restored, R.string.action_log_target_post, "c40a6e17"),
        ActionLogRowUi(base - 24 * 86_400_000L, R.string.action_log_action_community_changed, R.string.action_log_target_post, "12ab34cd"),
    )

    private fun capture(name: String, displayScale: DisplayScale = DisplayScale.Default, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = displayScale) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("actionlog-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun withEntries() = capture("entries") {
        ActionLogSheetContent(rows = rows, onClear = {}, onClose = {}, zone = ZoneOffset.UTC)
    }

    @Test
    fun empty() = capture("empty") {
        ActionLogSheetContent(rows = emptyList(), onClear = {}, onClose = {}, zone = ZoneOffset.UTC)
    }

    @Test
    fun largeFont() = capture("large-font", DisplayScale(fontScale = 2f)) {
        ActionLogSheetContent(rows = rows, onClear = {}, onClose = {}, zone = ZoneOffset.UTC)
    }

    @Test
    fun theRowOnThePanel() = capture("row") {
        ActionLogEntryRow(onOpen = {}, modifier = Modifier.padding(16.dp))
    }
}
