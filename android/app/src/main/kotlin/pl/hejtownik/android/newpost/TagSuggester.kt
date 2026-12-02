package pl.hejtownik.android.newpost

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.TagRepository
import kotlin.time.Duration

class TagSuggester(
    private val scope: CoroutineScope,
    private val tags: TagRepository,
    private val isLoggedIn: () -> Boolean,
) {
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private var answer: List<String> = emptyList()
    private var chosen: Set<String> = emptySet()
    private var draft: Pair<String, String>? = null
    private var lastAskedKey: String? = null
    private var pendingKey: String? = null
    private var job: Job? = null
    private var backoffJob: Job? = null
    private var backingOff = false

    fun onDraftChanged(title: String, content: String, chosenTags: Set<String>) {
        chosen = chosenTags.mapTo(HashSet()) { it.lowercase() }
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if ((cleanTitle + cleanContent).length < MIN_TEXT_LENGTH || chosen.size >= MAX_TAGS_PER_POST) {
            job?.cancel()
            job = null
            pendingKey = null
            draft = null
            answer = emptyList()
            publish()
            return
        }
        draft = cleanTitle to cleanContent
        publish()
        val key = keyOf(cleanTitle, cleanContent)
        if (key == pendingKey) return
        if (key == lastAskedKey) {

            job?.cancel()
            job = null
            pendingKey = null
            return
        }
        schedule(cleanTitle, cleanContent)
    }

    fun clear() {
        job?.cancel()
        backoffJob?.cancel()
        job = null
        backoffJob = null
        backingOff = false
        pendingKey = null
        lastAskedKey = null
        draft = null
        answer = emptyList()
        publish()
    }

    private fun schedule(title: String, content: String) {
        job?.cancel()
        val key = keyOf(title, content)
        pendingKey = key
        if (backingOff) return
        job = scope.launch {
            delay(DEBOUNCE_MILLIS)
            if (!isLoggedIn()) {
                pendingKey = null
                return@launch
            }
            val result = tags.tagSuggestions(title = title.ifEmpty { null }, content = content.ifEmpty { null }, limit = REQUESTED)
            lastAskedKey = key
            pendingKey = null
            when (result) {
                is ApiResult.Ok -> answer = result.value
                is ApiResult.Err -> {
                    answer = emptyList()
                    (result.error as? ApiError.RateLimited)?.let { startBackoff(it.retryAfter) }
                }
            }
            publish()
        }
    }

    private fun startBackoff(retryAfter: Duration?) {
        backingOff = true
        val wait = (retryAfter?.inWholeMilliseconds ?: 0L).coerceIn(BACKOFF_MILLIS, MAX_BACKOFF_MILLIS)
        backoffJob?.cancel()
        backoffJob = scope.launch {
            delay(wait)
            backingOff = false
            val current = draft ?: return@launch
            if (keyOf(current.first, current.second) != lastAskedKey) schedule(current.first, current.second)
        }
    }

    private fun publish() {
        _suggestions.value = answer.filter { it.lowercase() !in chosen }
    }

    private fun keyOf(title: String, content: String): String =
        "$title\u0000" + Hashtag.replace(content, " ").replace(Blanks, " ").trim()

    companion object {

        const val DEBOUNCE_MILLIS = 1000L

        const val MIN_TEXT_LENGTH = 20

        const val REQUESTED = 5

        const val MAX_TAGS_PER_POST = 5

        const val BACKOFF_MILLIS = 60_000L
        const val MAX_BACKOFF_MILLIS = 300_000L
    }
}

private val Blanks = Regex("""\s+""")
private val Hashtag = Regex("""(?<![\p{L}\p{N}_&/])#([\p{L}\p{N}_]+)""")

fun hashtagsIn(text: String): Set<String> = Hashtag.findAll(text.lowercase()).mapTo(LinkedHashSet()) { it.groupValues[1] }

fun appendTag(text: String, tag: String): String {
    val separator = if (text.isEmpty() || text.last().isWhitespace()) "" else " "
    return "$text$separator#$tag "
}
