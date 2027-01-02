package pl.hejtownik.android.commandcenter.demo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.hejtownik.android.commandcenter.ExceptionOutcome
import pl.hejtownik.android.commandcenter.WatchChange
import pl.hejtownik.android.commandcenter.WatchControls
import pl.hejtownik.android.commandcenter.WatchListState
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.IgnoredPost
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.foldForWatch
import kotlin.time.Clock
import kotlin.time.Instant

class DemoWatchControls(private val clock: Clock, entries: List<WatchEntry>) : WatchControls {
    private val state = MutableStateFlow<WatchListState>(WatchListState.Ready(WatchList(entries = entries)))
    private val compiled = MutableStateFlow<WatchMatcher?>(WatchMatcher.compile(entries))

    override val list: StateFlow<WatchListState> = state.asStateFlow()

    override val matcher: StateFlow<WatchMatcher?> = compiled.asStateFlow()

    private val held: WatchList get() = (state.value as WatchListState.Ready).list

    private fun change(next: WatchList) {
        val pruned = next.pruned(clock.now())
        compiled.value = WatchMatcher.compile(pruned.entries)
        state.value = WatchListState.Ready(pruned)
    }

    override val account: String? = "demo"

    private fun saved(next: WatchList): WatchChange {
        change(next)
        return WatchChange.Saved
    }

    override suspend fun ignoreAuthor(account: String?, username: String, until: Instant?): WatchChange =
        saved(held.withIgnoredAuthor(IgnoredAuthor(username, until), clock.now()))

    override suspend fun ignorePost(account: String?, slug: String, until: Instant): WatchChange =
        saved(held.withIgnoredPost(IgnoredPost(slug, until), clock.now()))

    override suspend fun snoozeEntry(account: String?, entryId: String, until: Instant): WatchChange =
        saved(held.let { list -> list.copy(entries = list.entries.map { if (it.id == entryId) it.copy(snoozeUntil = until) else it }) })

    override suspend fun addException(account: String?, entryId: String, matched: String, kind: ContentKind): ExceptionOutcome {
        val current = held
        val entry = current.entries.firstOrNull { it.id == entryId } ?: return ExceptionOutcome.Unavailable
        val text = matched.trim()
        if (text.isEmpty() || matched.any { it == '\n' || it == '\r' || it == ',' } || foldForWatch(text) == foldForWatch(entry.text)) return ExceptionOutcome.Ineffective
        if (entry.exceptions.any { foldForWatch(it) == foldForWatch(text) }) return ExceptionOutcome.AlreadyThere
        change(current.copy(entries = current.entries.map { if (it.id == entryId) it.copy(exceptions = it.exceptions + text) else it }))
        return ExceptionOutcome.Added
    }
}
