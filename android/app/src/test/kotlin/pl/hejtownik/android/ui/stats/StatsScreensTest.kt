package pl.hejtownik.android.ui.stats

import android.app.Application
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.stats.ChallengeCardUi
import pl.hejtownik.android.stats.ChallengesUiState
import pl.hejtownik.android.stats.RankingUiState
import pl.hejtownik.android.stats.RankingView
import pl.hejtownik.android.stats.StatsLoad
import pl.hejtownik.android.stats.StatsProblem
import pl.hejtownik.android.stats.UserStatsUiState
import pl.hejtownik.android.stats.achievement
import pl.hejtownik.android.stats.antiDoping
import pl.hejtownik.android.stats.cell
import pl.hejtownik.android.stats.rankingPage
import pl.hejtownik.android.stats.userPage
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.stats.ChallengeCatalogue
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class StatsScreensTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose
    private val zone = ZoneId.of("Europe/Warsaw")
    private val fetched = 1_766_660_100_000L

    private fun ranking(
        load: StatsLoad<pl.hejtownik.core.stats.RankingPage> = StatsLoad.Ready(rankingPage("rowerowyrownik"), fetched, stale = false),
        tag: String = "rowerowyrownik",
        view: RankingView = RankingView.Ranking,
        check: StatsLoad<pl.hejtownik.core.stats.AntiDopingCheck> = StatsLoad.Idle,
    ) = RankingUiState(
        tag = tag,
        challenge = ChallengeCatalogue.byTag(tag),
        paired = true,
        account = "kasia",
        view = view,
        year = 2026,
        month = 12,
        ranking = load,
        check = check,
        currentYear = 2026,
        currentMonth = 12,
    )

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) = compose.setContent { HejtownikTheme(dynamicColor = false) { content() } }



    @Test
    fun theListShowsTheCardsTheOwnFigureAndOpensARankingOnATap() {
        val opened = mutableListOf<String>()
        val first = ChallengeCatalogue.challenges.first()
        show {
            StatsChallengesContent(
                ChallengesUiState(
                    paired = true,
                    account = "kasia",
                    cards = ChallengeCatalogue.challenges.mapIndexed { i, c -> if (i == 0) ChallengeCardUi(c, cell("900 km"), "2026-12") else ChallengeCardUi(c) },
                ),
                StatsChallengesActions(onOpenRanking = { opened += it }),
            )
        }
        compose.onNodeWithText("Twój wynik (2026-12): 900 km").assertExists()
        compose.onNodeWithText("#${first.tag}").performClick()
        assertEquals(listOf(first.tag), opened)
        compose.onNodeWithText("Moje statystyki").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun theShortcutAsksTheScreenToLeaveForTheSiteFormOfThatChallengeAndNothingElse() {
        val left = mutableListOf<String>()
        val opened = mutableListOf<String>()
        val first = ChallengeCatalogue.challenges.first()
        show {
            StatsChallengesContent(
                ChallengesUiState(paired = true, account = "kasia", cards = ChallengeCatalogue.challenges.map { ChallengeCardUi(it) }),
                StatsChallengesActions(onOpenRanking = { opened += it }, onLeave = { left += it }),
            )
        }
        compose.onNode(hasContentDescription("Dodaj wpis w wyzwaniu ${first.tag}, otworzy stronę w przeglądarce")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("https://hejtostats.pl" + first.addPath), left)
        assertTrue(opened.isEmpty(), "the shortcut does not open the ranking")
    }

    @Test
    fun notPairedTheListSaysSoAndShowsNoCard() {
        show { StatsChallengesContent(ChallengesUiState(paired = false), StatsChallengesActions()) }
        compose.onNodeWithText("HejtoStats jest wyłączony").assertIsDisplayed()
        compose.onNodeWithText("Dodaj wpis").assertDoesNotExist()
    }



    @Test
    fun theOwnRowIsMarkedByWordsAndBothWayStatesAreSpoken() {
        val users = mutableListOf<String>()
        show { StatsRankingContent(ranking(), StatsRankingActions(onOpenUser = { users += it }), zone = zone) }
        compose.onNodeWithText("To Ty", useUnmergedTree = true).assertExists()
        compose.onNode(hasContentDescription("2. miejsce, to Ty, kasia, 900 km, wzrost, poprzednio: 757 km w analogicznym okresie miesiąc wcześniej")).assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("kasia"), users)
        compose.onNode(hasContentDescription("3. miejsce, ola, 400 km, spadek, poprzednio: 757 km w analogicznym okresie miesiąc wcześniej")).assertExists()
    }

    @Test
    fun anUnreadableCurrentPageIsTheSiteChangedItsFormatWithAWayToTheSiteNotAFailure() {
        val left = mutableListOf<String>()
        show {
            StatsRankingContent(
                ranking(load = StatsLoad.Failed(StatsProblem.FormatChanged)),
                StatsRankingActions(onLeave = { left += it }),
                zone = zone,
            )
        }
        compose.onNodeWithText("Strona zmieniła format").assertExists()
        compose.onNodeWithText("Spróbuj ponownie").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Otwórz na hejtostats.pl") and hasClickAction())
        compose.onAllNodes(hasText("Otwórz na hejtostats.pl") and hasClickAction())[0].performClick()
        assertEquals("https://hejtostats.pl/rowerowyrownik", left.single())
    }

    @Test
    fun theCheckViewAlsoSaysTheFormatChangedWhenItsPageCannotBeRead() {
        show { StatsRankingContent(ranking(view = RankingView.Check, check = StatsLoad.Failed(StatsProblem.FormatChanged)), StatsRankingActions(), zone = zone) }
        compose.onNodeWithText("Strona zmieniła format").assertExists()
    }

    @Test
    fun aReadCheckShowsTheThreeFiguresAndTheVerdict() {
        show {
            StatsRankingContent(
                ranking(view = RankingView.Check, check = StatsLoad.Ready(antiDoping("rowerowyrownik", difference = "12"), fetched, stale = false)),
                StatsRankingActions(),
                zone = zone,
            )
        }
        compose.onNodeWithText("Kontrola antydopingowa").assertExists()
        compose.onNodeWithText("Zliczony łączny dystans").assertExists()
        compose.onNodeWithText("Różnica: suma wpisów nie zgadza się z ostatnim postem").assertExists()
    }

    @Test
    fun aPauseSaysWhenAskingIsAllowedAgain() {
        val until = fetched + 20 * 60_000L
        show {
            StatsRankingContent(
                ranking(load = StatsLoad.Failed(StatsProblem.Paused(pl.hejtownik.android.stats.PauseReason.SiteAskedForBreak, until))),
                StatsRankingActions(),
                zone = zone,
            )
        }
        compose.onNodeWithText("Strona poprosiła o przerwę").assertExists()
        compose.onNodeWithText("Limit zapytań wykorzystany").assertDoesNotExist()
        compose.onNode(hasText("Spróbuj ponownie po", substring = true)).assertExists()
    }

    @Test
    fun aStalePageSaysItIsOlder() {
        show { StatsRankingContent(ranking(load = StatsLoad.Ready(rankingPage("rowerowyrownik"), fetched, stale = true)), StatsRankingActions(), zone = zone) }
        compose.onNode(hasText("Nie udało się odświeżyć, pokazuję dane z", substring = true)).assertExists()
    }

    @Test
    fun aChallengeWithoutACheckHasNoViewSwitch() {
        show { StatsRankingContent(ranking(tag = "bebensmalcu"), StatsRankingActions(), zone = zone) }
        compose.onNodeWithText("Kontrola").assertDoesNotExist()
    }

    @Test
    fun loadingAndEmptyHaveTheirOwnWords() {
        show { StatsRankingContent(ranking(load = StatsLoad.Loading), StatsRankingActions(), zone = zone) }
        compose.onNode(hasContentDescription("Wczytuję dane z hejtostats.pl")).assertExists()
    }

    @Test
    fun anEmptyPeriodSaysNobodyAddedAnything() {
        show { StatsRankingContent(ranking(load = StatsLoad.Ready(rankingPage("rowerowyrownik", rows = emptyList()), fetched, false)), StatsRankingActions(), zone = zone) }
        compose.onNodeWithText("Brak wpisów w tym okresie").assertExists()
    }

    @Test
    fun theMonthArrowsStepBackAndForwardAndTheForwardOneIsOffInTheCurrentMonth() {
        val steps = mutableListOf<Int>()
        show { StatsRankingContent(ranking().copy(month = 11), StatsRankingActions(onStepMonth = { steps += it }), zone = zone) }
        compose.onNodeWithContentDescription("Poprzedni miesiąc").assertHeightIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription("Następny miesiąc").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf(-1, 1), steps)
    }

    @Test
    fun theForwardArrowIsDisabledInTheCurrentMonth() {
        show { StatsRankingContent(ranking(), StatsRankingActions(), zone = zone) }
        compose.onNodeWithContentDescription("Następny miesiąc").assertIsNotEnabled()
    }

    @Test
    fun theScopeAndViewSwitchesReachTheirActions() {
        val scopes = mutableListOf<pl.hejtownik.android.stats.RankingScope>()
        val views = mutableListOf<RankingView>()
        show { StatsRankingContent(ranking(), StatsRankingActions(onSelectScope = { scopes += it }, onSelectView = { views += it }), zone = zone) }
        compose.onNodeWithText("Rok").performClick()
        compose.onNodeWithText("Kontrola").performClick()
        assertEquals(listOf(pl.hejtownik.android.stats.RankingScope.Year), scopes)
        assertEquals(listOf(RankingView.Check), views)
    }



    @Test
    fun anotherPersonHasNoAddButtonAndTheOwnPageHasOnePerKnownChallenge() {
        show { StatsUserContent(UserStatsUiState(name = "ola", paired = true, own = false, stats = StatsLoad.Ready(userPage("ola"), fetched, false)), StatsUserActions(), zone = zone) }
        compose.onNodeWithText("Dodaj wpis").assertDoesNotExist()
    }

    @Test
    fun theOwnPageOffersTheAddShortcutOnlyForChallengesTheAppKnows() {
        val left = mutableListOf<String>()
        show {
            StatsUserContent(
                UserStatsUiState(name = "kasia", paired = true, own = true, stats = StatsLoad.Ready(userPage("kasia"), fetched, false)),
                StatsUserActions(onLeave = { left += it }),
                zone = zone,
            )
        }
        compose.onNodeWithContentDescription("Dodaj wpis w wyzwaniu rowerowyrownik, otworzy stronę w przeglądarce").performClick()
        assertEquals(listOf("https://hejtostats.pl/rowerowyrownik/add"), left)
        compose.onNodeWithContentDescription("Dodaj wpis w wyzwaniu nowywyzwaniaznikad, otworzy stronę w przeglądarce").assertDoesNotExist()
    }

    @Test
    fun theTwoPartsOfAPersonsPageFailIndependently() {
        show {
            StatsUserContent(
                UserStatsUiState(
                    name = "ola",
                    paired = true,
                    stats = StatsLoad.Ready(userPage("ola"), fetched, false),
                    achievements = StatsLoad.Failed(StatsProblem.Offline),
                ),
                StatsUserActions(),
                zone = zone,
            )
        }
        compose.onNodeWithText("#rowerowyrownik").assertExists()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Brak połączenia"))
        compose.onNodeWithText("Brak połączenia").assertExists()
    }

    @Test
    fun aPersonWithoutStatsGetsASentenceNotAnError() {
        show { StatsUserContent(UserStatsUiState(name = "nikt", paired = true, stats = StatsLoad.Failed(StatsProblem.NotFound)), StatsUserActions(), zone = zone) }
        compose.onNodeWithText("Brak statystyk tej osoby").assertExists()
    }

    @Test
    fun theAchievementsListsTheLastHundredNoteAndTheRows() {
        show {
            StatsUserContent(
                UserStatsUiState(name = "ola", paired = true, stats = StatsLoad.Ready(userPage("ola"), fetched, false), achievements = StatsLoad.Ready(listOf(achievement("ola")), fetched, false)),
                StatsUserActions(),
                zone = zone,
            )
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Walnij setkę!"))
        compose.onNodeWithText("Walnij setkę!").assertExists()
    }



    @Test
    fun nothingIsOpenedBeforeTheConfirmationAndTheConfirmationOpensExactlyThatAddress() {
        val opened = mutableListOf<String>()
        var dismissed = 0
        show { StatsLeaveDialog(url = "https://hejtostats.pl/rowerowyrownik/add", mode = RouteMode.Off, onDismiss = { dismissed++ }, open = { opened += it; true }) }
        compose.onNodeWithText("Otworzyć w przeglądarce?").assertExists()
        compose.onNode(hasText("zalogujesz się tam kontem Hejto", substring = true)).assertExists()
        assertTrue(opened.isEmpty())
        compose.onNodeWithText("Otwórz").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(listOf("https://hejtostats.pl/rowerowyrownik/add"), opened)
        assertEquals(1, dismissed)
    }

    @Test
    fun cancellingOpensNothing() {
        val opened = mutableListOf<String>()
        var dismissed = 0
        show { StatsLeaveDialog(url = "https://hejtostats.pl/", mode = RouteMode.Off, onDismiss = { dismissed++ }, open = { opened += it; true }) }
        compose.onNodeWithText("Anuluj").performClick()
        assertTrue(opened.isEmpty())
        assertEquals(1, dismissed)
    }

    @Test
    fun withTorOnTheQuestionSaysTheBrowserIsOutsideTheRouteAndTheAddressIsVisible() {
        show { StatsLeaveDialog(url = "https://hejtostats.pl/", mode = RouteMode.Tor, onDismiss = {}, open = { true }) }
        compose.onNodeWithText("Otworzy to przeglądarkę poza Torem; Twój adres IP będzie widoczny.").assertExists()
        compose.onNode(hasText("zalogujesz się tam", substring = true)).assertDoesNotExist()
    }

    @Test
    fun aPhoneWithoutABrowserGetsASentenceAndTheDialogStaysUntilClosed() {
        var dismissed = 0
        show { StatsLeaveDialog(url = "https://hejtostats.pl/", mode = RouteMode.Off, onDismiss = { dismissed++ }, open = { false }) }
        compose.onNodeWithText("Otwórz").performClick()
        compose.onNodeWithText("Na tym telefonie nie ma przeglądarki, która otworzy tę stronę.").assertExists()
        assertEquals(0, dismissed)
        compose.onNodeWithText("Zamknij").performClick()
        assertEquals(1, dismissed)
    }
}
