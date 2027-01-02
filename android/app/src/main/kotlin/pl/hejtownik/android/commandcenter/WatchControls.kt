package pl.hejtownik.android.commandcenter

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.livewatch.hits.WatchHits
import pl.hejtownik.core.watch.ContentKind
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import kotlin.time.Instant

sealed interface WatchListState {
    data object Loading : WatchListState

    data object Unavailable : WatchListState

    class Ready(val list: WatchList) : WatchListState {
        override fun toString(): String = "Ready(redacted)"
    }
}

enum class ExceptionOutcome { Added, AlreadyThere, Ineffective, TooMany, Unavailable, NotKept }

enum class WatchChange { Saved, NotKept, Unavailable }

interface WatchControls {
    val list: StateFlow<WatchListState>
    val matcher: StateFlow<WatchMatcher?>

    val account: String?

    suspend fun ignoreAuthor(account: String?, username: String, until: Instant?): WatchChange

    suspend fun ignorePost(account: String?, slug: String, until: Instant): WatchChange

    suspend fun snoozeEntry(account: String?, entryId: String, until: Instant): WatchChange

    suspend fun addException(account: String?, entryId: String, matched: String, kind: ContentKind): ExceptionOutcome

    companion object {
        val None: WatchControls = object : WatchControls {
            override val list: StateFlow<WatchListState> = MutableStateFlow(WatchListState.Unavailable)
            override val matcher: StateFlow<WatchMatcher?> = MutableStateFlow(null)
            override val account: String? = null
            override suspend fun ignoreAuthor(account: String?, username: String, until: Instant?) = WatchChange.Unavailable
            override suspend fun ignorePost(account: String?, slug: String, until: Instant) = WatchChange.Unavailable
            override suspend fun snoozeEntry(account: String?, entryId: String, until: Instant) = WatchChange.Unavailable
            override suspend fun addException(account: String?, entryId: String, matched: String, kind: ContentKind) = ExceptionOutcome.Unavailable
        }
    }
}

interface WatchActions {
    fun ignoreAuthor(username: String, until: Instant?, result: (WatchChange) -> Unit = {})

    fun ignoreThread(slug: String, until: Instant, result: (WatchChange) -> Unit = {})

    fun snoozeWord(entryId: String, until: Instant, result: (WatchChange) -> Unit = {})

    fun falseAlarm(key: String)

    fun addException(key: String, entryId: String, matched: String, kind: ContentKind, result: (ExceptionOutcome) -> Unit)

    object None : WatchActions {
        override fun ignoreAuthor(username: String, until: Instant?, result: (WatchChange) -> Unit) = result(WatchChange.Unavailable)
        override fun ignoreThread(slug: String, until: Instant, result: (WatchChange) -> Unit) = result(WatchChange.Unavailable)
        override fun snoozeWord(entryId: String, until: Instant, result: (WatchChange) -> Unit) = result(WatchChange.Unavailable)
        override fun falseAlarm(key: String) = Unit
        override fun addException(key: String, entryId: String, matched: String, kind: ContentKind, result: (ExceptionOutcome) -> Unit) = result(ExceptionOutcome.Unavailable)
    }
}

internal fun WatchControls.hitsWatch(clock: kotlin.time.Clock): WatchHits {
    val controls = this
    return WatchHits(
        clock = clock,
        matcher = { controls.matcher.value },
        ignored = { author, slug, now ->
            val ready = controls.list.value as? WatchListState.Ready
            ready != null && ((author != null && ready.list.isAuthorIgnored(author, now)) || (slug != null && ready.list.isPostIgnored(slug, now)))
        },
    )
}
