package pl.hejtownik.android.commandcenter

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import pl.hejtownik.android.commandcenter.HotFixtures.now
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.android.ui.commandcenter.HotSpotsWidget
import pl.hejtownik.android.ui.commandcenter.HotThreadsWidget
import pl.hejtownik.android.ui.commandcenter.StaffActivityWidget
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceAvailability
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.hot.HotSpotsSnapshot
import pl.hejtownik.core.livewatch.hot.HotThreadsSnapshot
import pl.hejtownik.core.livewatch.source.LiveDecision
import pl.hejtownik.core.livewatch.source.StreamState
import pl.hejtownik.core.model.ModeratorLevel
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w360dp-h2400dp-xxhdpi")
class HotWidgetsTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun rawDescriptions(): List<String> = compose.onAllNodes(SemanticsMatcher("has a description") { SemanticsProperties.ContentDescription in it.config })
        .fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.ContentDescription] }

    private fun descriptions(): List<String> = rawDescriptions().map { it.replace("\u2068", "").replace("\u2069", "") }

    private fun isolated(text: String) = "\u2068$text\u2069"

    private fun threads(
        snapshot: HotThreadsSnapshot = HotFixtures.threads,
        source: SourceStatus? = healthySource(now),
        answered: Boolean = true,
        links: CommandCenterLinks = CommandCenterLinks.None,
    ) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            Surface { HotThreadsWidget(snapshot, source, answered, LivePhase.Running, now, links, onRetry = {}, modifier = Modifier.fillMaxWidth()) }
        }
    }

    private fun spots(snapshot: HotSpotsSnapshot = HotFixtures.spots, source: SourceStatus? = healthySource(now), answered: Boolean = true, links: CommandCenterLinks = CommandCenterLinks.None) =
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                Surface { HotSpotsWidget(snapshot, source, answered, LivePhase.Running, now, links, onRetry = {}, modifier = Modifier.fillMaxWidth()) }
            }
        }

    private fun staff(
        decisions: StreamState<LiveDecision> = HotFixtures.decisions,
        access: StaffAccess = StaffAccess.Aggregates,
        source: SourceStatus? = healthySource(now),
        links: CommandCenterLinks = CommandCenterLinks.None,
    ) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            Surface { StaffActivityWidget(decisions, access, source, LivePhase.Running, now, links, onRetry = {}, modifier = Modifier.fillMaxWidth()) }
        }
    }



    @Test
    fun eachThreadIsOneSentenceWithItsHeatCountsAndFlags() {
        threads()

        val burning = descriptions().single { it.startsWith("Awantura w komentarzach pod recenzją filmu. Płonie, 26 komentarzy, 11 autorów.") }
        assertTrue("Poprzednie 15 minut: 4 komentarzy." in burning, burning)
        assertTrue("Wulgarnych komentarzy: 26%." in burning, burning)
        assertTrue("Otwartych zgłoszeń: 3." in burning, burning)
        val warming = descriptions().single { it.startsWith("Jak parzyć herbatę") }
        assertTrue("Rozkręca się, 12 komentarzy, 6 autorów." in warming && "Wulgarnych" !in warming && "zgłoszeń" !in warming, warming)
        assertTrue(descriptions().any { it.startsWith("Wątek demo-wpis-7. Gorący, 17 komentarzy, 9 autorów.") }, "a thread without a title is named by its whole slug")
    }

    @Test
    fun aThreadOpensItsPostByTheWholeSlug() {
        val opened = mutableListOf<String>()
        threads(links = CommandCenterLinks(openPost = { opened += it }))

        compose.onNodeWithText(isolated("Awantura w komentarzach pod recenzją filmu"), useUnmergedTree = true).performClick()

        assertEquals(listOf("demo-wpis-12"), opened)
    }

    @Test
    fun isolatesOtherPeoplesWordsAndDropsTheirBidiControlsInTextAndInTheSentence() {
        val rlo = "\u202E"
        threads(HotThreadsSnapshot(listOf(HotFixtures.threads.threads.first().copy(title = "Wątek${rlo}odwrócony")), atLeast = false))
        compose.onNodeWithText(isolated("Wątekodwrócony"), useUnmergedTree = true).assertExists()
        assertTrue(rawDescriptions().any { "\u2068Wątekodwrócony\u2069" in it }, rawDescriptions().toString())
        assertTrue(rawDescriptions().none { rlo in it })
    }

    @Test
    fun aSpotNameAndAModeratorNameAreIsolatedToo() {
        val rlo = "\u202E"
        spots(HotSpotsSnapshot(listOf(HotFixtures.spots.spots.first().copy(name = "row${rlo}ery")), baselineKnown = true, observed = 3.hours))
        compose.onNodeWithText(isolated("rowery"), useUnmergedTree = true).assertExists()
        assertTrue(rawDescriptions().any { "\u2068rowery\u2069" in it } && rawDescriptions().none { rlo in it })
    }

    @Test
    fun aModeratorNameInTheBreakdownIsIsolated() {
        val rlo = "\u202E"
        val hostile = StreamState(items = (1..5).map { HotFixtures.decision(it, ago = (it * 10).minutes).copy(moderator = "ad${rlo}min") }, updatedAt = now - 5.seconds, revision = 1)
        staff(hostile, access = StaffAccess(ModeratorLevel.Admin, breakdownOptIn = true))
        assertTrue(rawDescriptions().any { it.startsWith("\u2068admin\u2069: ") }, rawDescriptions().toString())
        assertTrue(rawDescriptions().none { rlo in it })
    }

    @Test
    fun noThreadIsAnHonestEmptyLineAndTheRuleIsStated() {
        threads(HotThreadsSnapshot(emptyList(), atLeast = false))

        compose.onNodeWithText("Żaden wątek się nie rozkręca.").assertExists()
        compose.onNodeWithText("Wątek trafia tu od 8 komentarzy albo 4 autorów w 15 minut.").assertExists()
    }

    @Test
    fun theFloorIsSaidWhenTheFeedDoesNotReachBackAWholeWindow() {
        threads(HotFixtures.threads.copy(atLeast = true))

        compose.onNodeWithText("Liczby są co najmniej takie: aplikacja nie widziała jeszcze całych 15 minut.").assertExists()
    }

    @Test
    fun beforeTheFirstAnswerThereIsASkeletonAndARefusedSourceHidesTheWidget() {
        threads(HotThreadsSnapshot.Empty, source = healthySource(now, last = null), answered = false)
        assertTrue(descriptions().any { it == "Wczytywanie gorących wątków" })
        compose.onNodeWithText("Gorące wątki").assertExists()
    }

    @Test
    fun aRefusedCommentStreamHidesTheWholeWidget() {
        threads(source = healthySource(now, availability = SourceAvailability.Hidden))

        compose.onAllNodes(hasText("Gorące wątki")).fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
    }

    @Test
    fun aFailingSourceWithoutDataShowsWhatFailedAndARetry() {
        threads(HotThreadsSnapshot.Empty, source = healthySource(now, last = null, failures = 2, failure = FailureKind.Offline), answered = false)

        compose.onNodeWithText("Nie udało się pobrać: brak połączenia", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Ponów", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aMissedSourceGreysTheThreadsAndSaysHowOldTheyAre() {
        threads(source = healthySource(now, last = 3.minutes, interval = 25.seconds))

        compose.onNodeWithText("dane sprzed", substring = true).assertExists()
    }



    @Test
    fun eachPlaceIsOneSentenceAndAHotOneSaysSo() {
        spots()

        val hot = descriptions().single { it.startsWith("Społeczność rowery: 14 wpisów.") }
        assertTrue("Zwykle w tym czasie ok. 3, więcej niż zwykle." in hot && "Gorąco." in hot && "Otwartych zgłoszeń: 2." in hot, hot)
        val calm = descriptions().single { it.startsWith("Społeczność kuchnia: 6 wpisów.") }
        assertTrue("mniej niż zwykle" in calm && "Gorąco" !in calm, calm)
        assertTrue(descriptions().any { it.startsWith("Tag przepis: 4 wpisy.") && "tyle, co zwykle" in it })
    }

    @Test
    fun withoutABaselineTheWidgetShowsCountsAndSaysACompareIsComing() {
        spots(HotFixtures.spotsWithoutBaseline)

        compose.onNodeWithText("Porównanie za chwilę", substring = true).assertExists()
        assertTrue(descriptions().none { "zwykle" in it }, descriptions().toString())
    }

    @Test
    fun aCommunityAndATagOpenTheirOwnPages() {
        val communities = mutableListOf<String>()
        val tags = mutableListOf<String>()
        spots(links = CommandCenterLinks(openCommunity = { communities += it }, openTag = { tags += it }))

        compose.onNodeWithText(isolated("rowery"), useUnmergedTree = true).performClick()
        compose.onNodeWithText(isolated("rower"), useUnmergedTree = true).performClick()

        assertEquals(listOf("rowery"), communities)
        assertEquals(listOf("rower"), tags)
    }

    @Test
    fun noPlaceIsAnEmptyLine() {
        spots(HotSpotsSnapshot(emptyList(), baselineKnown = true, observed = 3.minutes))

        compose.onNodeWithText("Nic się nie zbiera w żadnym miejscu.").assertExists()
    }

    @Test
    fun aRefusedPostStreamHidesTheSpots() {
        spots(source = healthySource(now, availability = SourceAvailability.Hidden))

        assertTrue(compose.onAllNodes(hasText("Gorące miejsca")).fetchSemanticsNodes().isEmpty())
    }



    @Test
    fun theStaffAggregatesAreOneSentenceForEveryModerator() {
        staff(access = StaffAccess(ModeratorLevel.Moderator1, breakdownOptIn = true))

        val sentence = descriptions().single { it.startsWith("40 decyzji w 24 godziny.") }
        assertTrue("Rozstrzygnięte: 32, odrzucone: 8." in sentence && "Mediana czasu do decyzji" in sentence && "Działania:" in sentence, sentence)
        compose.onNodeWithText("Aktywność moderatorów").assertExists()
    }

    @Test
    fun noLevelBelowAdminEverSeesWhoDecidedEvenWithTheSwitchOn() {
        var access by mutableStateOf(StaffAccess(ModeratorLevel.User, breakdownOptIn = true))
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                Surface { StaffActivityWidget(HotFixtures.decisions, access, healthySource(now), LivePhase.Running, now, CommandCenterLinks.None, onRetry = {}) }
            }
        }
        for (level in ModeratorLevel.entries) {
            access = StaffAccess(level, breakdownOptIn = true)
            compose.waitForIdle()
            val seen = compose.onAllNodes(hasText("Kto rozstrzygał")).fetchSemanticsNodes().isNotEmpty() || descriptions().any { "demo_mod_" in it }
            assertEquals(level == ModeratorLevel.Admin, seen, "$level")
        }
    }

    @Test
    fun anAdminWhoDidNotSwitchTheBreakdownOnDoesNotSeeIt() {
        staff(access = StaffAccess(ModeratorLevel.Admin, breakdownOptIn = false))

        assertTrue(compose.onAllNodes(hasText("Kto rozstrzygał")).fetchSemanticsNodes().isEmpty())
        assertTrue(descriptions().none { "demo_mod_" in it })
    }

    @Test
    fun anAdminWithTheSwitchOnSeesWhoDecidedHowMany() {
        staff(access = StaffAccess(ModeratorLevel.Admin, breakdownOptIn = true))

        compose.onNodeWithText("Kto rozstrzygał").assertExists()
        assertEquals(3, descriptions().count { it.startsWith("demo_mod_") })
    }

    @Test
    fun noDecisionsInADayIsAnHonestEmptyLine() {
        staff(StreamState(items = emptyList(), updatedAt = now - 5.seconds, revision = 1))

        compose.onNodeWithText("Dziś jeszcze nic nie rozstrzygnięto.").assertExists()
    }

    @Test
    fun aCutListIsShownAsAFloor() {
        val cut = StreamState(items = (1..20).map { HotFixtures.decision(it, ago = (it * 10).minutes) }, updatedAt = now - 5.seconds, revision = 1)
        staff(cut)

        compose.onNodeWithText("20+", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Aplikacja czyta tylko ostatnie decyzje, więc to co najmniej tyle.", useUnmergedTree = true).assertExists()
    }

    @Test
    fun theOpenButtonLeadsToTheQueue() {
        var opened = 0
        staff(links = CommandCenterLinks(openAllReports = { opened++ }))

        compose.onNodeWithText("Otwórz kolejkę").performClick()

        assertEquals(1, opened)
    }

    @Test
    fun beforeTheFirstAnswerTheStaffWidgetIsASkeleton() {
        staff(StreamState(), source = healthySource(now, last = null))

        assertTrue(descriptions().any { it == "Wczytywanie decyzji" })
    }

    @Test
    fun aRefusedDecisionListHidesTheStaffWidgetForGood() {
        staff(source = healthySource(now, availability = SourceAvailability.Hidden))

        assertTrue(compose.onAllNodes(hasText("Aktywność moderatorów")).fetchSemanticsNodes().isEmpty())
    }
}
