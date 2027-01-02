package pl.hejtownik.android.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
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
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.HejtoAgeBadge
import pl.hejtownik.designsystem.component.HejtoDataVizSamples
import pl.hejtownik.designsystem.component.HejtoDeltaBaseline
import pl.hejtownik.designsystem.component.HejtoFreshnessLine
import pl.hejtownik.designsystem.component.HejtoFreshnessState
import pl.hejtownik.designsystem.component.HejtoNewItemsPill
import pl.hejtownik.designsystem.component.HejtoSeverity
import pl.hejtownik.designsystem.component.HejtoSeverityChip
import pl.hejtownik.designsystem.component.HejtoSparkline
import pl.hejtownik.designsystem.component.HejtoStatTile
import pl.hejtownik.designsystem.component.HejtoStatTileState
import pl.hejtownik.designsystem.component.HejtoTone
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class DataVizSemanticsTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun themed(content: @Composable () -> Unit) =
        compose.setContent { HejtownikTheme(dynamicColor = false) { Surface { content() } } }

    @Test
    fun aTileReadsAsOneSentenceWithTheDeltaAndTheChart() {
        themed {
            HejtoStatTile(
                "Oczekujące zgłoszenia", "14", baseline = HejtoDeltaBaseline.HourAgo, delta = 3, deltaTone = HejtoTone.Bad,
                series = HejtoDataVizSamples.Rising, modifier = Modifier,
            )
        }
        compose.onNodeWithContentDescription("Oczekujące zgłoszenia: 14, o 3 więcej niż godzinę temu. Wykres: 15 próbek, od 3 do 17, rośnie").assertExists()
    }

    @Test
    fun aTileWithTwoComparisonsReadsBothInOneSentence() {
        themed {
            HejtoStatTile(
                "Oczekujące zgłoszenia", "14", baseline = HejtoDeltaBaseline.HourAgo, delta = 3,
                secondBaseline = HejtoDeltaBaseline.SinceOpen, secondDelta = 1,
            )
        }
        compose.onNodeWithContentDescription("Oczekujące zgłoszenia: 14, o 3 więcej niż godzinę temu, o 1 więcej niż przy otwarciu").assertExists()
    }

    @Test
    fun aFallingDeltaAndAFlatOneAreWordedToo() {
        themed {
            Column {
                HejtoStatTile("Komentarze", "9", baseline = HejtoDeltaBaseline.YesterdaySameTime, delta = -2)
                HejtoStatTile("Wpisy", "5", baseline = HejtoDeltaBaseline.SinceOpen, delta = 0)
                HejtoStatTile("Trafienia", "0", baseline = HejtoDeltaBaseline.SinceOpen, delta = null)
            }
        }
        compose.onNodeWithContentDescription("Komentarze: 9, o 2 mniej niż wczoraj o tej porze").assertExists()
        compose.onNodeWithContentDescription("Wpisy: 5, tyle samo co przy otwarciu").assertExists()
        compose.onNodeWithContentDescription("Trafienia: 0, brak porównania").assertExists()
    }

    @Test
    fun anEmptyChartSaysSoAndAGapChartSaysItHasGaps() {
        themed {
            Column {
                HejtoSparkline(HejtoDataVizSamples.Empty)
                HejtoSparkline(HejtoDataVizSamples.WithGaps)
            }
        }
        compose.onNodeWithContentDescription("Wykres: za mało danych").assertExists()
        compose.onNodeWithContentDescription("Wykres: 10 próbek, od 4 do 12, rośnie, z przerwami").assertExists()
    }

    @Test
    fun aLoadingTileSaysItIsLoadingAndAStaleOneSaysHowOldItIs() {
        themed {
            Column {
                HejtoStatTile("Zgłoszenia", "", state = HejtoStatTileState.Loading)
                HejtoStatTile("Wpisy", "38", baseline = HejtoDeltaBaseline.HourAgo, delta = 5, state = HejtoStatTileState.Stale, staleNote = "dane sprzed 3 min")
            }
        }
        compose.onNodeWithContentDescription("Zgłoszenia: ładowanie").assertExists()
        compose.onNodeWithContentDescription("Wpisy: 38, o 5 więcej niż godzinę temu, dane sprzed 3 min").assertExists()
    }

    @Test
    fun aClickableTileIsAButtonAtLeast48dpTall() {
        var clicks = 0
        themed { HejtoStatTile("Zgłoszenia", "14", onClick = { clicks++ }, onClickLabel = "Otwórz kolejkę") }
        compose.onNodeWithContentDescription("Zgłoszenia: 14").assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun theFreshnessLineTicksEverySecondButIsAnnouncedNoFinerThanAMinute() {
        compose.mainClock.autoAdvance = false
        val start = 1_000_000_000L
        themed {
            HejtoFreshnessLine(HejtoFreshnessState.Live, lastUpdatedMillis = start - 12_000L, nowMillis = { start + compose.mainClock.currentTime })
        }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText("Zaktualizowano 12 s temu", useUnmergedTree = true).assertExists()
        compose.mainClock.advanceTimeBy(6_000)
        compose.onNodeWithText("Zaktualizowano 17 s temu", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Na żywo. Zaktualizowano mniej niż minutę temu").assertExists()
        compose.mainClock.advanceTimeBy(60_000)
        compose.onNodeWithText("Zaktualizowano 1 min temu", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aStaleStateSaysHowOldTheDataIs() {
        val now = 1_000_000_000L
        themed {
            Column {
                HejtoFreshnessLine(HejtoFreshnessState.Offline, lastUpdatedMillis = now - 3 * 60_000L, nowMillis = { now })
                HejtoFreshnessLine(HejtoFreshnessState.Paused, lastUpdatedMillis = null, nowMillis = { now })
            }
        }
        compose.onNodeWithContentDescription("Offline. Dane sprzed 3 minut").assertExists()
        compose.onNodeWithText("dane sprzed 3 min", useUnmergedTree = true).assertExists()
        compose.onNodeWithContentDescription("Wstrzymane. Brak danych").assertExists()
    }

    @Test
    fun theRefreshButtonIsA48dpTargetAndAlwaysWorks() {
        var refreshes = 0
        val now = 1_000_000_000L
        themed { HejtoFreshnessLine(HejtoFreshnessState.Live, lastUpdatedMillis = now, nowMillis = { now }, refreshing = true, onRefresh = { refreshes++ }) }
        compose.onNodeWithContentDescription("Odśwież").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, refreshes)
    }

    @Test
    fun thePillIsAButtonAtLeast48dpTallAndNeverShowsForZero() {
        var count by mutableIntStateOf(0)
        var clicks = 0
        themed { HejtoNewItemsPill(count, onClick = { clicks++ }) }
        compose.onNodeWithText("0 nowych").assertDoesNotExist()
        count = 3
        compose.waitForIdle()
        compose.onNodeWithContentDescription("3 nowe").assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun thePillAnnouncesAtMostOncePerTenSecondsAndSaysTheLatestCount() {
        compose.mainClock.autoAdvance = false
        var count by mutableIntStateOf(1)
        themed { HejtoNewItemsPill(count, onClick = {}) }
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithContentDescription("1 nowy").assertExists()
        count = 2
        compose.mainClock.advanceTimeBy(2_000)
        count = 5
        compose.mainClock.advanceTimeBy(2_000)
        count = 12
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithContentDescription("1 nowy").assertExists()
        compose.onNodeWithText("12 nowych").assertDoesNotExist()
        compose.mainClock.advanceTimeBy(8_000)
        compose.onNodeWithContentDescription("12 nowych").assertExists()
    }

    @Test
    fun badgesNameTheirStepInWordsNotOnlyInColour() {
        themed {
            Column {
                HejtoAgeBadge(4 * 60_000L)
                HejtoAgeBadge(3 * 3_600_000L)
                HejtoAgeBadge(9 * 3_600_000L)
                HejtoSeverityChip(HejtoSeverity.Alert)
            }
        }
        compose.onNodeWithContentDescription("Od 4 minut").assertExists()
        compose.onNodeWithContentDescription("Od 3 godzin, zalega").assertExists()
        compose.onNodeWithContentDescription("Od 9 godzin, mocno zalega").assertExists()
        compose.onNodeWithContentDescription("Waga: Alarm").assertExists()
    }
}
