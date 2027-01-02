package pl.hejtownik.android.mute

object HiddenPosts {
    const val MAX_SLUGS = 500
    const val MAX_SLUG_LENGTH = 200

    fun add(existing: List<String>, slug: String): List<String> {
        val cleaned = clean(slug) ?: return existing
        if (cleaned in existing) return existing
        val grown = existing + cleaned
        return if (grown.size > MAX_SLUGS) grown.takeLast(MAX_SLUGS) else grown
    }

    fun encode(slugs: List<String>): String = slugs.joinToString("\n")

    fun decode(stored: String?): List<String> {
        val kept = LinkedHashSet<String>()
        for (line in stored.orEmpty().lineSequence()) clean(line)?.let { kept += it }
        return kept.toList().takeLast(MAX_SLUGS)
    }

    private fun clean(raw: String): String? {
        val slug = raw.trim()
        if (slug.isEmpty() || slug.length > MAX_SLUG_LENGTH) return null
        if (slug.any { it.isWhitespace() || Character.isISOControl(it) }) return null
        return slug
    }
}
