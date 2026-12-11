package pl.hejtownik.android.editor

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.markup.Completion
import pl.hejtownik.core.markup.CompletionKind
import pl.hejtownik.core.markup.CompletionWord
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository
import kotlin.time.Duration

sealed interface CompletionItem {
    val kind: CompletionKind
    val value: String

    data class Person(override val value: String, val avatarUrl: String?, val rank: String?) : CompletionItem {
        override val kind: CompletionKind get() = CompletionKind.Mention
    }

    data class TagItem(override val value: String, val posts: Int) : CompletionItem {
        override val kind: CompletionKind get() = CompletionKind.Tag
    }
}

data class CompletionState(
    val word: CompletionWord? = null,
    val items: List<CompletionItem> = emptyList(),
    val highlighted: Int = -1,
) {
    val visible: Boolean get() = word != null && items.isNotEmpty()
}

class CompletionController(
    private val scope: CoroutineScope,
    private val users: UserRepository,
    private val tags: TagRepository,
    private val known: KnownPeople,
    private val debounceMillis: Long = DEBOUNCE_MILLIS,

    private val isBlocked: (String) -> Boolean = { false },
) {
    private val _state = MutableStateFlow(CompletionState())
    val state: StateFlow<CompletionState> = _state.asStateFlow()

    private val answers = object : LinkedHashMap<String, List<CompletionItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CompletionItem>>): Boolean = size > CACHED_WORDS
    }
    private var currentKey: String? = null
    private var job: Job? = null
    private var backoffJob: Job? = null
    private var backingOff = false
    private var dismissed: Pair<CompletionKind, Int>? = null
    private var focused = true
    private var lastText = ""
    private var lastCaret = -1

    fun onCaret(text: String, caret: Int) {
        lastText = text
        lastCaret = caret
        if (!focused) return
        val word = if (caret < 0) null else Completion.at(text, caret)
        if (word == null) {
            dismissed = null
            reset()
            return
        }
        if (dismissed == (word.kind to word.start)) {
            reset()
            return
        }
        dismissed = null
        val key = keyOf(word)
        if (key == currentKey) {
            _state.update { it.copy(word = word) }
            return
        }
        currentKey = key
        job?.cancel()
        job = null
        val local = localItems(word)
        val cached = answers[key]
        if (cached != null) {
            publish(word, merge(local, cached))
            return
        }

        val previous = _state.value
        val before = previous.word
        val carried = if (before != null && before.kind == word.kind && before.start == word.start && word.query.startsWith(before.query, ignoreCase = true)) {
            previous.items.filter { it.value.contains(word.query, ignoreCase = true) }
        } else {
            emptyList()
        }
        publish(word, merge(local, carried))
        if (word.query.length < Completion.MIN_QUERY || backingOff) return
        job = scope.launch {
            delay(debounceMillis)
            ask(word, key)
        }
    }

    fun onFocus(hasFocus: Boolean) {
        if (focused == hasFocus) return
        focused = hasFocus
        if (!hasFocus) {
            job?.cancel()
            job = null
            reset()
        } else {
            onCaret(lastText, lastCaret)
        }
    }

    fun dismiss() {
        val word = _state.value.word ?: return
        dismissed = word.kind to word.start
        reset()
    }

    fun moveHighlight(delta: Int): Boolean {
        val count = _state.value.items.size
        if (count == 0) return false
        val from = _state.value.highlighted
        if (from < 0 && delta < 0) return false
        val next = from + delta
        _state.update { it.copy(highlighted = if (next in 0 until count) next else -1) }
        return true
    }

    fun highlightedItem(): CompletionItem? = _state.value.let { s -> s.items.getOrNull(s.highlighted) }

    fun clear() {
        job?.cancel()
        backoffJob?.cancel()
        job = null
        backoffJob = null
        backingOff = false
        answers.clear()
        dismissed = null
        reset()
    }

    private fun reset() {
        job?.cancel()
        job = null
        currentKey = null
        _state.value = CompletionState()
    }

    private suspend fun ask(word: CompletionWord, key: String) {
        val result: ApiResult<List<CompletionItem>> = when (word.kind) {
            CompletionKind.Mention -> when (val r = users.search(word.query, page = 1, pageSize = REQUESTED)) {
                is ApiResult.Ok -> ApiResult.Ok(r.value.items.filter { !it.isBlocked }.map { CompletionItem.Person(it.username, it.avatar?.smallest(), it.rank) })
                is ApiResult.Err -> ApiResult.Err(r.error)
            }
            CompletionKind.Tag -> when (val r = tags.tags(word.query, page = 1, pageSize = REQUESTED)) {
                is ApiResult.Ok -> ApiResult.Ok(r.value.items.map { CompletionItem.TagItem(it.name, it.numPosts) })
                is ApiResult.Err -> ApiResult.Err(r.error)
            }
        }
        when (result) {
            is ApiResult.Ok -> {
                answers[key] = result.value
                if (currentKey != key) return
                val current = _state.value.word ?: return
                publish(current, merge(localItems(current), result.value))
            }

            is ApiResult.Err -> (result.error as? ApiError.RateLimited)?.let { startBackoff(it.retryAfter) }
        }
    }

    private fun startBackoff(retryAfter: Duration?) {
        backingOff = true
        val wait = (retryAfter?.inWholeMilliseconds ?: 0L).coerceIn(BACKOFF_MILLIS, MAX_BACKOFF_MILLIS)
        backoffJob?.cancel()
        backoffJob = scope.launch {
            delay(wait)
            backingOff = false
        }
    }

    private fun localItems(word: CompletionWord): List<CompletionItem> =
        if (word.kind == CompletionKind.Mention && word.query.length >= Completion.MIN_QUERY) {
            known.matching(word.query, LOCAL_LIMIT).map { CompletionItem.Person(it.name, it.avatarUrl, it.rank) }
        } else {
            emptyList()
        }

    private fun merge(local: List<CompletionItem>, remote: List<CompletionItem>): List<CompletionItem> {
        val seen = HashSet<String>()
        return (local + remote)
            .filter { it !is CompletionItem.Person || !isBlocked(it.value) }
            .filter { seen.add(it.value.lowercase()) }
            .take(REQUESTED)
    }

    private fun publish(word: CompletionWord, items: List<CompletionItem>) {
        val before = _state.value
        val kept = before.items.getOrNull(before.highlighted)?.value
        val highlighted = if (kept == null) -1 else items.indexOfFirst { it.value.equals(kept, ignoreCase = true) }
        _state.value = CompletionState(word = word, items = items, highlighted = highlighted)
    }

    private fun keyOf(word: CompletionWord) = "${word.kind}:${word.query.lowercase()}"

    private inline fun MutableStateFlow<CompletionState>.update(change: (CompletionState) -> CompletionState) {
        value = change(value)
    }

    companion object {

        const val DEBOUNCE_MILLIS = 250L

        const val REQUESTED = 10

        private const val LOCAL_LIMIT = 4
        private const val CACHED_WORDS = 40

        const val BACKOFF_MILLIS = 30_000L
        const val MAX_BACKOFF_MILLIS = 300_000L
    }
}
