package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Density
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.CompletionRowUi
import pl.hejtownik.designsystem.component.HejtoCompletionList
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CompletionScreenshotTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(name: String, mode: ThemeMode, fontScale: Float = 1f, content: @Composable () -> Unit) {
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(content = content) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().shoot("$name-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    private val people = listOf(
        person("Alicja_K", "Lider"),
        person("Alan", "Tytan"),
        person("alojzy.n", null),
    )

    private val tags = listOf(tag("kot", 12487), tag("koty", 30), tag("kotlin", 1))

    private fun person(name: String, rank: String?) = CompletionRowUi(
        key = "@$name",
        title = name,
        subtitle = rank,
        showAvatar = true,
        avatarUrl = null,
        description = rank?.let { "$name, $it" } ?: name,
        actionLabel = "Wstaw @$name",
    )

    private fun tag(name: String, posts: Int) = CompletionRowUi(
        key = "#$name",
        title = "#$name",
        subtitle = "Wpisy: $posts",
        showAvatar = false,
        avatarUrl = null,
        description = "Tag $name, Wpisy: $posts",
        actionLabel = "Wstaw #$name",
    )

    @Composable
    private fun List(rows: List<CompletionRowUi>, highlighted: Int) {
        Column(Modifier.padding(HejtoSpacing.l)) {
            HejtoCompletionList(rows = rows, highlighted = highlighted, onPick = {}, listDescription = "Podpowiedzi: ${rows.size}")
        }
    }

    @Test
    fun peopleLight() = capture("completion-people", ThemeMode.Light) { List(people, highlighted = -1) }

    @Test
    fun peopleDark() = capture("completion-people", ThemeMode.Dark) { List(people, highlighted = 1) }

    @Test
    fun tagsLight() = capture("completion-tags", ThemeMode.Light) { List(tags, highlighted = 0) }

    @Test
    fun peopleLargeFont() = capture("completion-people-font2", ThemeMode.Light, fontScale = 2f) { List(people, highlighted = 0) }

    @Test
    fun aLongListScrollsInsideAFixedHeight() = capture("completion-long", ThemeMode.Light) {
        List((1..10).map { person("Uzytkownik$it", "Lider") }, highlighted = -1)
    }
}
