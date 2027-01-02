package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.drafts.DraftsUiState
import pl.hejtownik.android.editor.DraftKind
import pl.hejtownik.android.editor.DraftRow
import pl.hejtownik.android.ui.drafts.DraftsActions
import pl.hejtownik.android.ui.drafts.DraftsContent
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class DraftsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val now = 1_798_800_000_000L
    private val rows = listOf(
        DraftRow("post-edit:moj-pierwszy-wpis", DraftKind.PostEdit, "moj-pierwszy-wpis", "Poprawiłem literówkę w drugim akapicie", now - 5 * 60_000L, listOf("post-edit:moj-pierwszy-wpis")),
        DraftRow("post:1", DraftKind.NewPost, null, "Dzisiaj chciałem opowiedzieć o rowerowej wyprawie nad morze, która zaczęła się od zepsutego łańcucha", now - 3 * 3_600_000L, listOf("post:1")),
        DraftRow("comment:jak-dlugo-gotowac-jajka", DraftKind.Comment, "jak-dlugo-gotowac-jajka", "Zgadzam się z przedmówcą, siedem minut to dokładnie tyle, ile trzeba", now - 26 * 3_600_000L, listOf("comment:jak-dlugo-gotowac-jajka")),
        DraftRow("comment:ala-ma-kota", DraftKind.Comment, "ala-ma-kota", "", now - 3 * 86_400_000L, listOf("comment:ala-ma-kota")),
    )
    private val full = DraftsUiState(loggedIn = true, rows = rows, now = now)
    private val severalPosts = DraftsUiState(
        loggedIn = true,
        now = now,
        rows = listOf(
            DraftRow("post:3", DraftKind.NewPost, null, "Ranking najlepszych przepisów na bigos", now - 2 * 60_000L, listOf("post:3")),
            DraftRow("post:1", DraftKind.NewPost, null, "Dzisiaj chciałem opowiedzieć o rowerowej wyprawie nad morze", now - 3 * 3_600_000L, listOf("post:1")),
            DraftRow("post:2", DraftKind.NewPost, null, "Tytuł znaleziska o starych mapach", now - 26 * 3_600_000L, listOf("post:2", "post:2:title")),
            DraftRow("comment:ala-ma-kota", DraftKind.Comment, "ala-ma-kota", "Zgadzam się z przedmówcą", now - 3 * 86_400_000L, listOf("comment:ala-ma-kota")),
        ),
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
            compose.onRoot().shoot("drafts-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Composable
    private fun Screen(state: DraftsUiState) = DraftsContent(state, DraftsActions(), zone = ZoneOffset.UTC)

    @Test
    fun list() = capture("list") { Screen(full) }

    @Test
    fun severalNewPosts() = capture("several-posts") { Screen(severalPosts) }

    @Test
    fun largeFont() = capture("large-font", DisplayScale(fontScale = 2f)) { Screen(full) }

    @Test
    fun empty() = capture("empty") { Screen(DraftsUiState(loggedIn = true, now = now)) }

    @Test
    fun guest() = capture("guest") { Screen(DraftsUiState(loggedIn = false, now = now)) }

    @Test
    fun confirmDeleteAll() = capture("confirm") { Screen(full.copy(confirmDeleteAll = true)) }
}
