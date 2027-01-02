package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import pl.hejtownik.android.commandcenter.WatchActions
import pl.hejtownik.android.commandcenter.WatchPresence
import pl.hejtownik.android.commandcenter.WatchWidgetState
import pl.hejtownik.android.commandcenter.healthySource
import pl.hejtownik.android.ui.commandcenter.CommandCenterLinks
import pl.hejtownik.android.ui.commandcenter.WatchFeedWidget
import pl.hejtownik.android.ui.commandcenter.WatchMatchSheetContent
import pl.hejtownik.android.ui.commandcenter.WatchSeriesSheetContent
import pl.hejtownik.core.livewatch.FailureKind
import pl.hejtownik.core.livewatch.LivePhase
import pl.hejtownik.core.livewatch.SourceStatus
import pl.hejtownik.core.livewatch.hits.WatchCardView
import pl.hejtownik.core.livewatch.hits.WatchFeedItem
import pl.hejtownik.core.livewatch.hits.WatchReason
import pl.hejtownik.core.livewatch.hits.WatchSeriesView
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h1500dp-xxhdpi")
class WatchFeedScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)

    private fun ok() = healthySource(now)

    private fun card(
        n: Int,
        text: String,
        word: String,
        severity: WatchSeverity,
        intent: WatchIntent,
        ageSeconds: Int,
        author: String = "autor_$n",
        kind: ContentKind = ContentKind.Post,
        extra: List<WatchReason> = emptyList(),
    ): WatchCardView {
        val start = text.indexOf(word)
        return WatchCardView(
            key = "item:$n",
            kind = kind,
            contentId = "uuid-$n",
            postSlug = "wpis-$n",
            author = author,
            at = now - ageSeconds.seconds,
            severity = severity,
            intent = intent,
            snippet = Snippet(text, listOf(start until start + word.length)),
            snippetInTitle = false,
            reasons = listOf(WatchReason("e-$word", word, EntryKind.Word, MatchMode.Inflected, word)) + extra,
        )
    }

    private val first = card(1, "Gwarantowany zysk, wystarczy kliknąć w ten link i odebrać nagrodę.", "Gwarantowany", WatchSeverity.Alert, WatchIntent.Act, 40)
    private val second = card(2, "Co za afera w komentarzach, wszyscy się kłócą od rana.", "afera", WatchSeverity.Warn, WatchIntent.Watch, 3 * 60, kind = ContentKind.Comment)
    private val third = card(3, "Zwykła dyskusja, tylko jedno słowo budzi wątpliwość: skandal.", "skandal", WatchSeverity.Info, WatchIntent.Watch, 11 * 60)
    private val members = List(6) { card(10 + it, "Odbierz nagrodę numer $it, kliknij tutaj.", "nagrodę", WatchSeverity.Warn, WatchIntent.Act, 30 + it * 60, author = "seria_x", kind = ContentKind.Comment) }
    private val series = WatchSeriesView("seria_x", members)

    private fun state(items: List<WatchFeedItem>, checked: Int = 214) =
        WatchWidgetState(WatchPresence.Ready, items, checked = checked, hitsLastHour = items.size, alertSerial = 0, suggestions = mapOf("e-afera" to listOf("aferzysta", "aferałka", "aferom")))

    @Composable
    private fun Panel(
        watch: WatchWidgetState,
        posts: SourceStatus = ok(),
        comments: SourceStatus = ok(),
        loaded: Boolean = true,
        paused: Boolean = false,
    ) {
        Column(Modifier.fillMaxWidth().padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
            WatchFeedWidget(
                watch = watch,
                postsSource = posts,
                commentsSource = comments,
                postsLoaded = loaded,
                commentsLoaded = loaded,
                phase = LivePhase.Running,
                paused = paused,
                now = now,
                links = CommandCenterLinks(canModerate = { true }),
                actions = WatchActions.None,
                onOpenEditor = {},
                onRetry = {},
            )
        }
    }

    private fun capture(name: String, scale: DisplayScale = DisplayScale.Default, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = scale) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("commandcenter-watch-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    @Test
    fun normal() = capture("normal") { Panel(state(listOf(first, second, third))) }

    @Test
    fun withASeries() = capture("series") { Panel(state(listOf(series, second, third))) }

    @Test
    fun empty() = capture("empty") { Panel(state(emptyList(), checked = 214)) }

    @Test
    fun noList() = capture("no-list") { Panel(WatchWidgetState(WatchPresence.NoList)) }

    @Test
    fun loading() = capture("loading") {
        val none = healthySource(now, last = null)
        Panel(WatchWidgetState(WatchPresence.Ready), posts = none, comments = none, loaded = false)
    }

    @Test
    fun error() = capture("error") {
        val bad = healthySource(now, last = null, failures = 2, failure = FailureKind.Offline)
        Panel(WatchWidgetState(WatchPresence.Ready), posts = bad, comments = bad, loaded = false)
    }

    @Test
    fun stale() = capture("stale") {
        val old = healthySource(now, last = 3.minutes, failures = 2, failure = FailureKind.ServerError)
        Panel(state(listOf(first, second)), posts = old, comments = old)
    }

    @Test
    fun paused() = capture("paused") { Panel(state(listOf(first, second)), paused = true) }

    @Test
    fun matchSheet() = capture("sheet") {
        WatchMatchSheetContent(
            card = card(2, "Co za afera w komentarzach, wszyscy się kłócą od rana.", "afera", WatchSeverity.Warn, WatchIntent.Watch, 3 * 60, kind = ContentKind.Comment),
            suggestions = state(emptyList()).suggestions,
            now = now,
            links = CommandCenterLinks(canModerate = { true }),
            actions = WatchActions.None,
            onBackToSeries = null,
            onClose = {},
            zone = ZoneId.of("UTC"),
            falseAlarmOpen = true,
        )
    }

    @Test
    fun seriesSheet() = capture("series-sheet") {
        WatchSeriesSheetContent(series = series, now = now, actions = WatchActions.None, onOpenMember = {}, onClose = {}, zone = ZoneId.of("UTC"))
    }

    @Test
    fun largeFont() = capture("large-font", DisplayScale(fontScale = 2f)) { Panel(state(listOf(first, second))) }
}
