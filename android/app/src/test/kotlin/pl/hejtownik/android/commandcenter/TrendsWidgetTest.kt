package pl.hejtownik.android.commandcenter

import android.app.Application
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.screenshots.TrendsNow
import pl.hejtownik.android.screenshots.TrendsZone
import pl.hejtownik.android.screenshots.gappedHistory
import pl.hejtownik.android.screenshots.justStartedHistory
import pl.hejtownik.android.screenshots.trendsHistory
import pl.hejtownik.android.ui.commandcenter.TrendsCard
import pl.hejtownik.android.ui.commandcenter.TrendsWidget
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.TrendPeriod
import pl.hejtownik.core.livewatch.Trends
import pl.hejtownik.core.livewatch.TrendsSnapshot
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h1500dp-xxhdpi")
class TrendsWidgetTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun show(trends: TrendsSnapshot, period: TrendPeriod = TrendPeriod.Day) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            Surface { TrendsCard(trends, period, onPeriod = {}, now = TrendsNow, modifier = Modifier.fillMaxWidth(), zone = TrendsZone) }
        }
    }

    private fun descriptions(): List<String> = compose.onAllNodes(SemanticsMatcher("has a description") { SemanticsProperties.ContentDescription in it.config })
        .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.ContentDescription] }

    @Test
    fun withNothingCollectedItSaysSoAndNeverDrawsAFlatLine() {
        show(Trends.compute(LiveHistory(object : Clock {
            override fun now(): Instant = TrendsNow
        }), TrendsNow))

        compose.onNodeWithText("Liczone z tego urządzenia. Dane zbierają się, gdy centrum jest otwarte.").assertExists()
        assertTrue(descriptions().count { it.endsWith("Za mało danych. Zbieram, gdy centrum jest otwarte") } == 3, descriptions().toString())
        compose.onAllNodes(hasText("Za mało danych. Zbieram, gdy centrum jest otwarte"), useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue(it.size == 3) }
    }

    @Test
    fun aFirstShortSessionSaysSinceWhenItStartedCollecting() {
        show(Trends.compute(justStartedHistory(), TrendsNow))

        compose.onNodeWithText("Liczone z tego urządzenia, od 08:50").assertExists()
        compose.onAllNodes(hasText("Za mało danych. Zbieram od 08:50"), useUnmergedTree = true).fetchSemanticsNodes().let { assertTrue(it.size == 3) }
    }

    @Test
    fun anEarlierDayIsNamedWithItsDate() {
        show(Trends.compute(trendsHistory(), TrendsNow))

        compose.onNodeWithText("Liczone z tego urządzenia, od", substring = true).assertExists()
        assertTrue(compose.onAllNodes(hasText("od 1", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun eachChartIsOneSpokenSentenceWithTheRangeTheChangeAndTheCoverage() {
        show(Trends.compute(gappedHistory(), TrendsNow))

        val sentences = descriptions().filter { it.startsWith("Nowe wpisy na godzinę, ostatnie 24 godziny: średnio ") }
        assertTrue(sentences.size == 1, descriptions().toString())
        val text = sentences.single()
        assertTrue("na godzinę, ostatnio" in text && "najmniej" in text && "najwięcej" in text, text)
        assertTrue("brak porównania" in text, "no yesterday was collected: $text")
        assertTrue("z przerwami" in text, "the closed hours are named: $text")
        assertTrue(Regex("""Aplikacja była otwarta przez \d+% okresu""").containsMatchIn(text), text)
        assertTrue(descriptions().any { it.startsWith("Oczekujące zgłoszenia, ostatnie 24 godziny: teraz ") })
    }

    @Test
    fun theGapsAreExplainedAndNothingIsFilledIn() {
        show(Trends.compute(gappedHistory(), TrendsNow))

        compose.onNodeWithText("Przerwy w wykresie to czas, gdy aplikacja była zamknięta. Nic w nich nie jest dopisywane.").assertExists()
    }

    @Test
    fun theDemoHistoryShowsAChangeAgainstTheSameTimeBefore() {
        show(Trends.compute(trendsHistory(), TrendsNow), TrendPeriod.Week)

        assertTrue(descriptions().any { "niż tydzień temu o tej porze" in it }, descriptions().toString())
        compose.onNodeWithText("Zmiana liczona z przedziałów zebranych w obu okresach, o tej samej porze.").assertExists()
    }

    @Test
    fun tappingAPeriodSwitchesTheWholeCard() {
        val trends = Trends.compute(trendsHistory(), TrendsNow)
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                Surface { TrendsWidget(trends, TrendsNow, zone = TrendsZone) }
            }
        }
        assertTrue(descriptions().any { "ostatnie 24 godziny" in it })

        compose.onNodeWithText("30 dni").performClick()

        assertTrue(descriptions().any { "ostatnie 30 dni" in it }, descriptions().toString())
        assertTrue(descriptions().none { "ostatnie 24 godziny" in it })
    }

    @Test
    fun theTitleIsAHeading() {
        show(Trends.compute(trendsHistory(), TrendsNow))

        compose.onAllNodes(hasText("Trendy") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().let { assertTrue(it.size == 1) }
    }
}
