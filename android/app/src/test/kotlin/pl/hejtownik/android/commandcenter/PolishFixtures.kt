package pl.hejtownik.android.commandcenter

import pl.hejtownik.android.commandcenter.demo.DemoStates
import pl.hejtownik.android.screenshots.TrendsNow
import pl.hejtownik.android.screenshots.trendsHistory
import pl.hejtownik.core.livewatch.Trends
import pl.hejtownik.core.livewatch.hits.WatchCardView
import pl.hejtownik.core.livewatch.hits.WatchFeedItem
import pl.hejtownik.core.livewatch.hits.WatchReason
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Snippet
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchSeverity
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal object PolishFixtures {
    val now: Instant = TrendsNow

    private fun card(n: Int, text: String, word: String, severity: WatchSeverity, intent: WatchIntent, ageMinutes: Int, kind: ContentKind = ContentKind.Post): WatchCardView {
        val start = text.indexOf(word)
        return WatchCardView(
            key = "item:$n",
            kind = kind,
            contentId = "uuid-$n",
            postSlug = "wpis-$n",
            author = "autor_$n",
            at = now - ageMinutes.minutes,
            severity = severity,
            intent = intent,
            snippet = Snippet(text, listOf(start until start + word.length)),
            snippetInTitle = false,
            reasons = listOf(WatchReason("e-$word", word, EntryKind.Word, MatchMode.Inflected, word)),
        )
    }

    val watchItems: List<WatchFeedItem> = listOf(
        card(1, "Gwarantowany zysk, wystarczy kliknąć w ten link i odebrać nagrodę.", "Gwarantowany", WatchSeverity.Alert, WatchIntent.Act, 1),
        card(2, "Co za afera w komentarzach, wszyscy się kłócą od rana.", "afera", WatchSeverity.Warn, WatchIntent.Watch, 4, ContentKind.Comment),
        card(3, "Zwykła dyskusja, tylko jedno słowo budzi wątpliwość: skandal.", "skandal", WatchSeverity.Info, WatchIntent.Watch, 11),
    )

    fun fullState(): Pair<CommandCenterScreenState.Ready, LiveWidgets> {
        val base = DemoStates.surge
        val state = base.panel.state.copy(
            trends = Trends.compute(trendsHistory(), now),
            watch = WatchWidgetState(WatchPresence.Ready, watchItems, checked = 214, hitsLastHour = watchItems.size, alertSerial = 0),
            hotThreads = HotFixtures.threads,
            hotSpots = HotFixtures.spots,
        )
        return base.panel.copy(state = state) to base.widgets.copy(decisions = HotFixtures.decisions)
    }
}
