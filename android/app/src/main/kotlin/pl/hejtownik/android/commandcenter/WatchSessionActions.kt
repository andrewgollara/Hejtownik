package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.core.livewatch.hits.WatchHits
import pl.hejtownik.core.watch.ContentKind
import kotlin.time.Instant

internal class SessionWatchActions(
    private val controls: WatchControls,
    private val hits: WatchHits,
    private val scope: CoroutineScope,
) : WatchActions {
    override fun ignoreAuthor(username: String, until: Instant?, result: (WatchChange) -> Unit) {
        val account = controls.account
        scope.launch { report(controls.ignoreAuthor(account, username, until), result) { hits.forgetAuthor(username) } }
    }

    override fun ignoreThread(slug: String, until: Instant, result: (WatchChange) -> Unit) {
        val account = controls.account
        scope.launch { report(controls.ignorePost(account, slug, until), result) { hits.forgetPost(slug) } }
    }

    override fun snoozeWord(entryId: String, until: Instant, result: (WatchChange) -> Unit) {
        val account = controls.account
        scope.launch { report(controls.snoozeEntry(account, entryId, until), result) { hits.forgetEntry(entryId) } }
    }

    private inline fun report(change: WatchChange, result: (WatchChange) -> Unit, forget: () -> Unit) {
        if (change != WatchChange.Unavailable) forget()
        result(change)
    }

    override fun falseAlarm(key: String) = hits.dismiss(key)

    override fun addException(key: String, entryId: String, matched: String, kind: ContentKind, result: (ExceptionOutcome) -> Unit) {
        val account = controls.account
        scope.launch {
            val outcome = controls.addException(account, entryId, matched, kind)
            if (outcome == ExceptionOutcome.Added || outcome == ExceptionOutcome.AlreadyThere) hits.dismiss(key)
            result(outcome)
        }
    }
}
