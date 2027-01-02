package pl.hejtownik.core.livewatch.demo

import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.MatchMode
import pl.hejtownik.core.watch.Obfuscation
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchIntent
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.WatchSeverity
import pl.hejtownik.core.watch.WatchStarterSet

object DemoWatchList {
    private fun word(
        text: String,
        intent: WatchIntent,
        severity: WatchSeverity,
        match: MatchMode = MatchMode.Inflected,
    ) = WatchEntry(
        id = "demo-$text",
        text = text,
        kind = EntryKind.Word,
        match = match,
        severity = severity,
        intent = intent,
        scope = WatchScope.Both,
        obfuscation = Obfuscation.Standard,
    )

    val own: List<WatchEntry> = listOf(
        word("nagroda", WatchIntent.Act, WatchSeverity.Alert),
        word("oszustwo", WatchIntent.Act, WatchSeverity.Alert),
        word("zarób", WatchIntent.Act, WatchSeverity.Warn),
        word("darmowy", WatchIntent.Act, WatchSeverity.Warn),
        word("gwarantowany", WatchIntent.Act, WatchSeverity.Warn),
        word("afera", WatchIntent.Watch, WatchSeverity.Warn),
        word("skandal", WatchIntent.Watch, WatchSeverity.Warn),
        word("awantura", WatchIntent.Watch, WatchSeverity.Info),
        word("kłócić", WatchIntent.Watch, WatchSeverity.Info),
    )

    val entries: List<WatchEntry> get() = own + WatchStarterSet.entries()
}
