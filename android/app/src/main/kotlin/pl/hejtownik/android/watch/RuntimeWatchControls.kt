package pl.hejtownik.android.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import pl.hejtownik.android.commandcenter.ExceptionOutcome
import pl.hejtownik.android.commandcenter.WatchChange
import pl.hejtownik.android.commandcenter.WatchControls
import pl.hejtownik.android.commandcenter.WatchListState
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.EntryKind
import pl.hejtownik.core.watch.IgnoredAuthor
import pl.hejtownik.core.watch.IgnoredPost
import pl.hejtownik.core.watch.WatchContent
import pl.hejtownik.core.watch.WatchEntry
import pl.hejtownik.core.watch.WatchLimits
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import pl.hejtownik.core.watch.WatchScope
import pl.hejtownik.core.watch.foldForWatch
import pl.hejtownik.core.watch.stripInvisible
import kotlin.time.Clock
import kotlin.time.Instant

class RuntimeWatchControls(
    private val runtime: WatchRuntime,
    private val clock: Clock,
    scope: CoroutineScope,
) : WatchControls {
    override val list: StateFlow<WatchListState> = runtime.state.map { state ->
        when (state) {
            WatchState.Loading -> WatchListState.Loading
            is WatchState.Ready -> WatchListState.Ready(state.list)
            WatchState.Unavailable, WatchState.Unreadable -> WatchListState.Unavailable
        }
    }.stateIn(scope, SharingStarted.Eagerly, WatchListState.Unavailable)

    override val matcher: StateFlow<WatchMatcher?> get() = runtime.matcher

    override val account: String? get() = runtime.currentAccount

    override suspend fun ignoreAuthor(account: String?, username: String, until: Instant?): WatchChange =
        changed(runtime.update(account) { it.withIgnoredAuthor(IgnoredAuthor(username, until), clock.now()) })

    override suspend fun ignorePost(account: String?, slug: String, until: Instant): WatchChange =
        changed(runtime.update(account) { it.withIgnoredPost(IgnoredPost(slug, until), clock.now()) })

    override suspend fun snoozeEntry(account: String?, entryId: String, until: Instant): WatchChange =
        changed(runtime.update(account) { list -> list.copy(entries = list.entries.map { if (it.id == entryId) it.copy(snoozeUntil = until) else it }) })

    override suspend fun addException(account: String?, entryId: String, matched: String, kind: ContentKind): ExceptionOutcome {
        val current = (runtime.state.value as? WatchState.Ready)?.list ?: return ExceptionOutcome.Unavailable
        val plan = planException(current, entryId, matched, kind, clock.now())
        if (plan.outcome != ExceptionOutcome.Added) return plan.outcome
        var outcome = ExceptionOutcome.Added
        val update = runtime.update(account) { list ->
            val again = planException(list, entryId, matched, kind, clock.now())
            val next = again.entry
            outcome = again.outcome
            if (again.outcome == ExceptionOutcome.Added && next != null) list.copy(entries = list.entries.map { if (it.id == entryId) next else it }) else list
        }
        return when {
            update == WatchUpdate.Unavailable -> ExceptionOutcome.Unavailable
            outcome != ExceptionOutcome.Added -> outcome
            update == WatchUpdate.NotKept -> ExceptionOutcome.NotKept
            else -> ExceptionOutcome.Added
        }
    }

    private fun changed(update: WatchUpdate): WatchChange = when (update) {
        WatchUpdate.Saved -> WatchChange.Saved
        WatchUpdate.NotKept -> WatchChange.NotKept
        WatchUpdate.Unavailable -> WatchChange.Unavailable
    }
}

internal class ExceptionPlan(val outcome: ExceptionOutcome, val entry: WatchEntry? = null) {
    override fun toString(): String = "ExceptionPlan($outcome)"
}

internal fun planException(list: WatchList, entryId: String, matched: String, kind: ContentKind, now: Instant): ExceptionPlan {
    val entry = list.entries.firstOrNull { it.id == entryId } ?: return ExceptionPlan(ExceptionOutcome.Unavailable)
    if (matched.any { it == '\n' || it == '\r' || it == ',' }) return ExceptionPlan(ExceptionOutcome.Ineffective)
    val text = stripInvisible(matched).trim()
    if (text.isEmpty() || text.length > WatchLimits.MAX_EXCEPTION_TEXT) return ExceptionPlan(ExceptionOutcome.Ineffective)
    val folded = foldForWatch(text)
    if (folded.isEmpty() || folded == foldForWatch(entry.text)) return ExceptionPlan(ExceptionOutcome.Ineffective)
    if (entry.exceptions.any { foldForWatch(it) == folded }) return ExceptionPlan(ExceptionOutcome.AlreadyThere)
    if (entry.exceptions.size >= WatchLimits.MAX_EXCEPTIONS) return ExceptionPlan(ExceptionOutcome.TooMany)
    val draft = EntryDraft.of(entry).let { it.copy(exceptions = (entry.exceptions + text).joinToString("\n")) }
    if (checkDraft(draft, list).problem != null) return ExceptionPlan(ExceptionOutcome.Ineffective)
    val next = draft.toEntry(entry.id)
    if (next.exceptions.size != entry.exceptions.size + 1 || next.exceptions.last() != text) return ExceptionPlan(ExceptionOutcome.Ineffective)
    val live = WatchMatcher.compile(listOf(next.copy(enabled = true, snoozeUntil = null)))
    if (live.scan(WatchContent(kind, null, text), now).hits.isNotEmpty()) return ExceptionPlan(ExceptionOutcome.Ineffective)
    val own = when (entry.kind) {
        EntryKind.Domain -> listOf("https://", entry.text, "/").joinToString("")
        else -> entry.text
    }
    val ownKinds = if (entry.scope == WatchScope.Comments) listOf(ContentKind.Comment) else if (entry.scope == WatchScope.Posts) listOf(ContentKind.Post) else listOf(kind)
    if (ownKinds.any { live.scan(WatchContent(it, null, own), now).hits.isEmpty() }) return ExceptionPlan(ExceptionOutcome.Ineffective)
    return ExceptionPlan(ExceptionOutcome.Added, next)
}
