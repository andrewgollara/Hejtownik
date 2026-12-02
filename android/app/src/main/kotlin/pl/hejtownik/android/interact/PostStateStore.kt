package pl.hejtownik.android.interact

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import pl.hejtownik.core.model.Post

class PostStateStore {

    private val lock = Any()
    private var clock = 0L
    private val entries = HashMap<String, PostFlags>()
    private val touchedAt = HashMap<String, Long>()
    private val writesInFlight = HashMap<String, Int>()

    private val _state = MutableStateFlow<Map<String, PostFlags>>(emptyMap())

    val state: StateFlow<Map<String, PostFlags>> = _state.asStateFlow()

    fun stamp(): Long = synchronized(lock) { clock }

    fun get(slug: String): PostFlags? = synchronized(lock) { entries[slug] }

    fun seed(post: Post, since: Long): Post = synchronized(lock) {
        seedLocked(post, since).also { publish() }
    }

    fun seedAll(posts: List<Post>, since: Long): List<Post> = synchronized(lock) {
        posts.map { seedLocked(it, since) }.also { publish() }
    }

    private fun seedLocked(post: Post, since: Long): Post {
        val known = entries[post.slug]
        val inFlight = (writesInFlight[post.slug] ?: 0) > 0
        val changedLater = (touchedAt[post.slug] ?: 0L) > since
        if (known != null && (inFlight || changedLater)) return post.withFlags(known)
        entries[post.slug] = post.flags()
        return post
    }

    fun update(slug: String, transform: (PostFlags) -> PostFlags): Boolean = synchronized(lock) {
        val before = entries[slug] ?: return false
        val after = transform(before)
        if (after == before) return false
        entries[slug] = after
        touchedAt[slug] = ++clock
        publish()
        true
    }

    fun beginWrite(slug: String) = synchronized(lock) {
        writesInFlight[slug] = (writesInFlight[slug] ?: 0) + 1
        touchedAt[slug] = ++clock
    }

    fun endWrite(slug: String) = synchronized(lock) {
        val left = (writesInFlight[slug] ?: return@synchronized) - 1
        if (left > 0) writesInFlight[slug] = left else writesInFlight.remove(slug)
        touchedAt[slug] = ++clock
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        touchedAt.clear()
        writesInFlight.clear()
        clock++
        publish()
    }

    private fun publish() {
        _state.value = HashMap(entries)
    }
}
