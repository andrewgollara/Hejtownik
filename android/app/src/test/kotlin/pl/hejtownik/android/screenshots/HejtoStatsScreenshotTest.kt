package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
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
import pl.hejtownik.android.stats.PauseReason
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
import pl.hejtownik.android.ui.stats.StatsChallengesActions
import pl.hejtownik.android.ui.stats.StatsChallengesContent
import pl.hejtownik.android.ui.stats.StatsRankingActions
import pl.hejtownik.android.ui.stats.StatsRankingContent
import pl.hejtownik.android.ui.stats.StatsUserActions
import pl.hejtownik.android.ui.stats.StatsUserContent
import pl.hejtownik.core.stats.ChallengeCatalogue
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class HejtoStatsScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose
    private val zone = ZoneId.of("Europe/Warsaw")
    private val fetched = 1_766_660_100_000L

    private fun capture(name: String, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface(Modifier.fillMaxSize()) { content() } } }
        for (each in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = each
            compose.waitForIdle()
            compose.onRoot().shoot("hejtostats-$name-${if (each == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    private fun ranking(
        load: StatsLoad<pl.hejtownik.core.stats.RankingPage> = StatsLoad.Ready(rankingPage("rowerowyrownik"), fetched, stale = false),
        view: RankingView = RankingView.Ranking,
        check: StatsLoad<pl.hejtownik.core.stats.AntiDopingCheck> = StatsLoad.Idle,
        problem: StatsProblem? = null,
    ) = RankingUiState(
        tag = "rowerowyrownik",
        challenge = ChallengeCatalogue.byTag("rowerowyrownik"),
        paired = true,
        account = "kasia",
        view = view,
        year = 2026,
        month = 12,
        ranking = load,
        check = check,
        refreshProblem = problem,
        currentYear = 2026,
        currentMonth = 12,
    )

    @Test
    fun challenges() = capture("challenges") {
        StatsChallengesContent(
            ChallengesUiState(
                paired = true,
                account = "kasia",
                cards = ChallengeCatalogue.challenges.mapIndexed { i, c -> if (i < 2) ChallengeCardUi(c, cell("900 km"), "2026-12") else ChallengeCardUi(c) },
            ),
            StatsChallengesActions(),
        )
    }

    @Test
    fun notPaired() = capture("not-paired") { StatsChallengesContent(ChallengesUiState(paired = false), StatsChallengesActions()) }

    @Test
    fun rankingMonth() = capture("ranking") { StatsRankingContent(ranking(), StatsRankingActions(), zone = zone) }

    @Test
    fun rankingStale() = capture("ranking-stale") {
        StatsRankingContent(ranking(load = StatsLoad.Ready(rankingPage("rowerowyrownik"), fetched, stale = true), problem = StatsProblem.Paused(PauseReason.SiteAskedForBreak, fetched + 600_000L)), StatsRankingActions(), zone = zone)
    }

    @Test
    fun check() = capture("check") {
        StatsRankingContent(ranking(view = RankingView.Check, check = StatsLoad.Ready(antiDoping("rowerowyrownik", "12"), fetched, false)), StatsRankingActions(), zone = zone)
    }

    @Test
    fun formatChanged() = capture("format-changed") { StatsRankingContent(ranking(load = StatsLoad.Failed(StatsProblem.FormatChanged)), StatsRankingActions(), zone = zone) }

    @Test
    fun offline() = capture("offline") { StatsRankingContent(ranking(load = StatsLoad.Failed(StatsProblem.Offline)), StatsRankingActions(), zone = zone) }

    @Test
    fun user() = capture("user") {
        StatsUserContent(
            UserStatsUiState(name = "kasia", paired = true, own = true, stats = StatsLoad.Ready(userPage("kasia"), fetched, false), achievements = StatsLoad.Ready(listOf(achievement("kasia")), fetched, false)),
            StatsUserActions(),
            zone = zone,
        )
    }
}
