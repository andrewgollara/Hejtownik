package pl.hejtownik.android.mute

import pl.hejtownik.core.model.Post
import java.util.concurrent.atomic.AtomicInteger

data class MuteMatch(val entry: String, val isTag: Boolean)

class MutePost internal constructor(internal val segments: List<List<String>>, internal val hashtags: Set<String>)

class MuteRules private constructor(private val compiled: List<Compiled>) {

    private class Compiled(val entry: String, val key: String, val isTag: Boolean, val tokens: List<String>)

    val isEmpty: Boolean get() = compiled.isEmpty()

    fun firstMatch(post: Post): MuteMatch? = if (compiled.isEmpty()) null else firstMatch(prepare(post))

    fun firstMatch(post: MutePost, exempt: String? = null): MuteMatch? {
        val skip = exempt?.let(::fold)
        for (rule in compiled) {
            if (rule.key == skip) continue
            val hit = if (rule.isTag) rule.tokens[0] in post.hashtags else post.segments.any { contains(it, rule.tokens) }
            if (hit) return MuteMatch(rule.entry, rule.isTag)
        }
        return null
    }

    companion object {
        const val SCAN_LIMIT = 20_000

        val None = MuteRules(emptyList())

        internal val prepared = AtomicInteger()

        private val Token = Regex("""[\p{L}\p{N}]+""")
        private val Hashtag = Regex("""#([\p{L}\p{N}_]+)""")
        private val MarkdownTarget = Regex("""\]\([^()\n]{0,2048}\)""")
        private val BareUrl = Regex("""(?:https?://|www\.)\S+""", RegexOption.IGNORE_CASE)

        internal fun withoutLinkTargets(text: String): String = BareUrl.replace(MarkdownTarget.replace(text, "]"), " ")

        fun prepare(post: Post): MutePost {
            prepared.incrementAndGet()
            val title = withoutLinkTargets(post.title.take(SCAN_LIMIT))
            val body = withoutLinkTargets(post.content.ifBlank { post.contentPlain.ifBlank { post.excerpt } }.take(SCAN_LIMIT))
            val tagNames = post.tags.map { fold(it.name).trimStart('#') }
            val segments = ArrayList<List<String>>(2 + tagNames.size)
            segments += tokensOf(title)
            segments += tokensOf(body)
            for (name in tagNames) segments += tokensOf(name)
            val hashtags = HashSet<String>(tagNames)
            for (text in listOf(title, body)) Hashtag.findAll(fold(text)).forEach { hashtags += it.groupValues[1] }
            return MutePost(segments, hashtags)
        }

        fun of(entries: List<String>): MuteRules = MuteRules(
            entries.mapNotNull { entry ->
                val tag = MuteEntries.isTag(entry)
                val tokens = tokensOf(entry.removePrefix("#"))
                when {
                    tokens.isEmpty() -> null
                    tag -> Compiled(entry, fold(entry), true, listOf(fold(entry.trimStart('#')).replace(" ", "")))
                    else -> Compiled(entry, fold(entry), false, tokens)
                }
            },
        )

        private fun tokensOf(text: String): List<String> = Token.findAll(fold(text)).map { it.value }.toList()

        private fun contains(haystack: List<String>, needle: List<String>): Boolean {
            if (needle.size > haystack.size) return false
            val last = haystack.size - needle.size
            for (start in 0..last) {
                if (haystack[start] != needle[0]) continue
                var k = 1
                while (k < needle.size && haystack[start + k] == needle[k]) k++
                if (k == needle.size) return true
            }
            return false
        }
    }
}
