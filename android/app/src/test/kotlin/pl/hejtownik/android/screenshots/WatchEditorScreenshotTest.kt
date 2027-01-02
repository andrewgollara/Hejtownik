package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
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
import pl.hejtownik.android.ui.watch.WatchEditorActions
import pl.hejtownik.android.ui.watch.WatchEditorContent
import pl.hejtownik.android.watch.EntryDraft
import pl.hejtownik.android.watch.IgnoredRow
import pl.hejtownik.android.watch.TesterResult
import pl.hejtownik.android.watch.WatchEditorUi
import pl.hejtownik.android.watch.WatchFilter
import pl.hejtownik.android.watch.WatchNotice
import pl.hejtownik.android.watch.WatchPhase
import pl.hejtownik.android.watch.WatchScreen
import pl.hejtownik.android.watch.checkDraft
import pl.hejtownik.android.watch.runTester
import pl.hejtownik.android.watch.testDraft
import pl.hejtownik.android.watch.watchRows
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.designsystem.theme.DisplayScale
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h2200dp-xxhdpi")
class WatchEditorScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)
    private var zone: TimeZone? = null
    private var locale: Locale? = null

    @Before
    fun fixTheClockAndTheLanguage() {
        zone = TimeZone.getDefault()
        locale = Locale.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.forLanguageTag("pl-PL"))
    }

    @After
    fun restore() {
        zone?.let { TimeZone.setDefault(it) }
        locale?.let { Locale.setDefault(it) }
    }

    private val entries = listOf(
        WatchEntry("1", "alfa", EntryKind.Word, MatchMode.Inflected, WatchSeverity.Alert, WatchIntent.Act, WatchScope.Both),
        WatchEntry("2", "beta", EntryKind.Word, MatchMode.Exact, WatchSeverity.Warn, WatchIntent.Watch, WatchScope.Comments, exceptions = listOf("betaversum")),
        WatchEntry("3", "gamma delta", EntryKind.Phrase, MatchMode.Exact, WatchSeverity.Info, WatchIntent.Watch, WatchScope.Both, note = "notatka"),
        WatchEntry("4", "przyklad.pl", EntryKind.Domain, MatchMode.Exact, WatchSeverity.Warn, WatchIntent.Act, WatchScope.Posts),
        WatchEntry("5", "omega", EntryKind.Word, MatchMode.Prefix, WatchSeverity.Warn, WatchIntent.Watch, WatchScope.Both, enabled = false),
        WatchEntry("6", "sigma", EntryKind.Word, MatchMode.Inflected, WatchSeverity.Info, WatchIntent.Watch, WatchScope.Both, snoozeUntil = now + 5.hours),
    )

    private fun ui(
        screen: WatchScreen = WatchScreen.List,
        list: WatchList = WatchList(entries = entries, ignoredAuthors = listOf(IgnoredAuthor("jan_k", now + 2.days), IgnoredAuthor("stały", null))),
        notice: WatchNotice? = null,
        sampleResult: TesterResult? = null,
        testerResult: TesterResult? = null,
    ): WatchEditorUi {
        val page = screen as? WatchScreen.Entry
        return WatchEditorUi(
            now = now,
            phase = WatchPhase.Ready,
            screen = screen,
            filter = WatchFilter.All,
            rows = watchRows(list, WatchFilter.All, now),
            total = list.entries.size,
            actCount = list.entries.count { it.intent == WatchIntent.Act },
            watchCount = list.entries.count { it.intent == WatchIntent.Watch },
            ignoredAuthors = list.ignoredAuthors.map { IgnoredRow(it.username, it.until) },
            ignoredPosts = listOf(IgnoredRow("watek-przyklad", now + 1.days)),
            saveFailed = false,
            skipped = 0,
            notice = notice,
            check = page?.let { checkDraft(it.draft, list) },
            sampleResult = sampleResult,
            testerResult = testerResult,
            starter = null,
            import = null,
            canExport = list.entries.isNotEmpty(),
        )
    }

    private fun capture(name: String, ui: WatchEditorUi, displayScale: DisplayScale = DisplayScale.Default) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false, displayScale = displayScale) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    WatchEditorContent(ui = ui, actions = WatchEditorActions())
                }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("watch-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    private fun form(draft: EntryDraft, sample: String, saveTried: Boolean = false): Pair<WatchScreen.Entry, TesterResult?> {
        val page = WatchScreen.Entry(session = 1, draft = draft, sample = sample, sampleKind = ContentKind.Comment, saveTried = saveTried)
        return page to testDraft(draft, sample, ContentKind.Comment, now)
    }

    @Test
    fun theList() = capture("list", ui(notice = WatchNotice(WatchNotice.Kind.Saved)))

    @Test
    fun theEmptyList() = capture("empty", ui(list = WatchList()))

    @Test
    fun theFormWithALiveExample() {
        val (page, result) = form(EntryDraft.of(entries[0]).copy(exceptions = "alfabet", note = "tylko do czytania"), "Ale ALFA tu jest, a alfabet nie")
        capture("form", ui(screen = page, sampleResult = result))
    }

    @Test
    fun theFormWithARefusedEntry() {
        val (page, result) = form(EntryDraft().withKind(EntryKind.Word).withText("dwa slowa").withMatch(MatchMode.Contains), "")
        capture("form-error", ui(screen = page.let { WatchScreen.Entry(1, it.draft, "", ContentKind.Comment, saveTried = true) }, sampleResult = result))
    }

    @Test
    fun theSampleBox() {
        val matcher = WatchMatcher.compile(entries)
        val text = "Ktoś napisał alfa i beta w jednym zdaniu, a potem jeszcze coś zupełnie innego."
        val result = runTester(matcher, entries, text, ContentKind.Comment, now)
        capture("tester", ui(screen = WatchScreen.Tester(1, text, ContentKind.Comment), testerResult = result))
    }

    @Test
    fun theMuteList() = capture("ignored", ui(screen = WatchScreen.Ignored))

    @Test
    fun theListAtTheLargestFont() = capture("list-large-font", ui(), DisplayScale(fontScale = 2f))

    @Test
    fun theFormAtTheLargestFont() {
        val (page, result) = form(EntryDraft.of(entries[1]), "beta tu jest")
        capture("form-large-font", ui(screen = page, sampleResult = result), DisplayScale(fontScale = 2f))
    }
}
