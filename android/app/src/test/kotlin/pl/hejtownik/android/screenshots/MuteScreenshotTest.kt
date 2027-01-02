package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.mute.MuteMatch
import pl.hejtownik.android.mute.MuteNotice
import pl.hejtownik.android.mute.MuteSettingsState
import pl.hejtownik.android.ui.feed.MutedCountLine
import pl.hejtownik.android.ui.feed.MutedPausedRow
import pl.hejtownik.android.ui.feed.MutedPostRow
import pl.hejtownik.android.ui.mute.MuteListContent
import pl.hejtownik.designsystem.component.HejtoPostMoreMenu
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class MuteScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private var locale: Locale? = null
    private var zone: TimeZone? = null

    @Before
    fun fixTheLanguage() {
        locale = Locale.getDefault()
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.forLanguageTag("pl-PL"))
    }

    @After
    fun restore() {
        locale?.let { Locale.setDefault(it) }
        zone?.let { TimeZone.setDefault(it) }
    }

    private fun capture(name: String, content: @Composable () -> Unit) = captureWith(name, {}, content)

    private fun captureWith(name: String, afterComposed: () -> Unit, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        afterComposed()
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("mute-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    private fun screen(state: MuteSettingsState): @Composable () -> Unit = {
        MuteListContent(state = state, onAdd = { true }, onTyping = {}, onRemove = {}, onClear = {}, onBack = {})
    }

    @Test
    fun theListWithEntries() = capture("list", screen(MuteSettingsState(entries = listOf("kawa", "szybki kot", "#herbata", "zażółć"))))

    @Test
    fun theListWithHiddenPosts() = capture(
        "hidden",
        screen(MuteSettingsState(entries = listOf("kawa"), hidden = listOf("kot-na-dachu-a1b2c3", "pies-w-ogrodzie-d4e5f6", "bardzo-dlugi-adres-wpisu-ktory-nie-miesci-sie-w-jednej-linii-g7h8i9"))),
    )

    @Test
    fun theCardMenuWithTheHideEntry() = captureWith(
        "hide-menu",
        { compose.onNodeWithContentDescription("Więcej opcji wpisu").performClick() },
    ) {
        Box(Modifier.size(width = 320.dp, height = 360.dp).padding(16.dp), contentAlignment = Alignment.TopEnd) {
            HejtoPostMoreMenu(favorited = false, followed = false, onFavoriteToggle = {}, onFollowToggle = {}, onHide = {}, onReport = {})
        }
    }

    @Test
    fun theEmptyList() = capture("empty", screen(MuteSettingsState()))

    @Test
    fun aRefusedEntry() = capture("refused", screen(MuteSettingsState(entries = listOf("kawa"), notice = MuteNotice.Duplicate)))

    @Test
    fun theCollapsedRows() = capture("rows") {
        Column(Modifier.padding(16.dp)) {
            MutedCountLine(count = 7)
            MutedPostRow(match = MuteMatch("kawa", isTag = false), onReveal = {})
            MutedPostRow(match = MuteMatch("#herbata", isTag = true), onReveal = {}, modifier = Modifier.padding(top = 8.dp))
            MutedPausedRow(onContinue = {})
        }
    }
}
