package pl.hejtownik.core.watch

import kotlin.time.Instant

enum class EntryKind { Word, Phrase, Domain }

enum class MatchMode { Exact, Inflected, Prefix, Contains }

enum class WatchSeverity { Info, Warn, Alert }

enum class WatchScope { Posts, Comments, Both }

enum class Obfuscation { Off, Standard, Strict }

enum class WatchIntent { Act, Watch }

enum class ContentKind { Post, Comment }

object WatchLimits {
    const val MAX_ENTRIES = 300
    const val MIN_TEXT = 2
    const val MAX_TEXT = 64
    const val MAX_PHRASE_WORDS = 6
    const val MIN_CONTAINS_LETTERS = 5
    const val MAX_EXCEPTIONS = 20
    const val MAX_EXCEPTION_TEXT = 64
    const val MAX_NOTE = 200
    const val MAX_ID = 64
    const val MAX_IMPORT_BYTES = 64 * 1024
    const val MAX_SCANNED_CHARS = 4000

    const val MAX_RAW_SCANNED_CHARS = 4 * MAX_SCANNED_CHARS
    const val MAX_SNIPPET = 160
    const val MAX_MATCHED_CHARS = 64
    const val MAX_MATCHED_HITS = 20
    const val MAX_RANGES_PER_ENTRY = 32
    const val MAX_IGNORED_AUTHORS = 500
    const val MAX_IGNORED_POSTS = 500
    const val MAX_LIST_BYTES = 1024 * 1024
}

data class WatchEntry(
    val id: String,
    val text: String,
    val kind: EntryKind = EntryKind.Word,
    val match: MatchMode = MatchMode.Inflected,
    val severity: WatchSeverity = WatchSeverity.Warn,
    val intent: WatchIntent = WatchIntent.Watch,
    val scope: WatchScope = WatchScope.Both,
    val obfuscation: Obfuscation = Obfuscation.Standard,
    val exceptions: List<String> = emptyList(),
    val note: String? = null,
    val enabled: Boolean = true,
    val snoozeUntil: Instant? = null,
) {
    override fun toString(): String = "WatchEntry(kind=$kind, severity=$severity, intent=$intent, enabled=$enabled)"

    fun isSnoozedAt(now: Instant): Boolean = snoozeUntil?.let { now < it } ?: false

    fun appliesTo(content: ContentKind): Boolean = when (scope) {
        WatchScope.Both -> true
        WatchScope.Posts -> content == ContentKind.Post
        WatchScope.Comments -> content == ContentKind.Comment
    }
}

data class IgnoredAuthor(val username: String, val until: Instant? = null) {
    fun isActiveAt(now: Instant): Boolean = until?.let { now < it } ?: true

    override fun toString(): String = "IgnoredAuthor(permanent=${until == null})"
}

data class IgnoredPost(val slug: String, val until: Instant) {
    fun isActiveAt(now: Instant): Boolean = now < until

    override fun toString(): String = "IgnoredPost()"
}

data class WatchList(
    val version: Int = CURRENT_VERSION,
    val entries: List<WatchEntry> = emptyList(),
    val ignoredAuthors: List<IgnoredAuthor> = emptyList(),
    val ignoredPosts: List<IgnoredPost> = emptyList(),
) {
    override fun toString(): String = "WatchList(entries=${entries.size}, ignoredAuthors=${ignoredAuthors.size}, ignoredPosts=${ignoredPosts.size})"

    fun pruned(now: Instant): WatchList = copy(
        ignoredAuthors = ignoredAuthors.filter { it.isActiveAt(now) }.takeLast(WatchLimits.MAX_IGNORED_AUTHORS),
        ignoredPosts = ignoredPosts.filter { it.isActiveAt(now) }.takeLast(WatchLimits.MAX_IGNORED_POSTS),
    )

    fun withIgnoredAuthor(author: IgnoredAuthor, now: Instant): WatchList {
        val rest = ignoredAuthors.filter { !it.username.equals(author.username, ignoreCase = true) }
        return copy(ignoredAuthors = rest + author).pruned(now)
    }

    fun withIgnoredPost(post: IgnoredPost, now: Instant): WatchList {
        val rest = ignoredPosts.filter { it.slug != post.slug }
        return copy(ignoredPosts = rest + post).pruned(now)
    }

    fun withoutIgnoredAuthor(username: String): WatchList =
        copy(ignoredAuthors = ignoredAuthors.filter { !it.username.equals(username, ignoreCase = true) })

    fun withoutIgnoredPost(slug: String): WatchList = copy(ignoredPosts = ignoredPosts.filter { it.slug != slug })

    fun isAuthorIgnored(username: String, now: Instant): Boolean =
        ignoredAuthors.any { it.username.equals(username, ignoreCase = true) && it.isActiveAt(now) }

    fun isPostIgnored(slug: String, now: Instant): Boolean = ignoredPosts.any { it.slug == slug && it.isActiveAt(now) }

    companion object {
        const val CURRENT_VERSION = 1
    }
}

data class Snippet(val text: String, val highlights: List<IntRange>) {
    override fun toString(): String = "Snippet(length=${text.length}, highlights=${highlights.size})"
}

data class WatchMatch(
    val contentKind: ContentKind,
    val contentId: String,
    val postSlug: String?,
    val authorName: String?,
    val createdAt: Instant?,
    val entryIds: List<String>,
    val severity: WatchSeverity,
    val intent: WatchIntent,
    val snippet: Snippet,
    val matched: List<String> = emptyList(),
    val snippetInTitle: Boolean = false,
) {
    override fun toString(): String = "WatchMatch(kind=$contentKind, severity=$severity, intent=$intent, entries=${entryIds.size})"
}

enum class WatchEntryProblem {
    BadId,
    BadTextLength,
    NotOneWord,
    PhraseWordCount,
    ContainsTooShort,
    BadDomain,
    TooManyExceptions,
    BadException,
    NoteTooLong,
}

fun WatchEntry.problem(): WatchEntryProblem? {
    if (id.isBlank() || id.length > WatchLimits.MAX_ID) return WatchEntryProblem.BadId
    val trimmed = text.trim()
    if (trimmed.length < WatchLimits.MIN_TEXT || trimmed.length > WatchLimits.MAX_TEXT) return WatchEntryProblem.BadTextLength
    if (exceptions.size > WatchLimits.MAX_EXCEPTIONS) return WatchEntryProblem.TooManyExceptions
    if (exceptions.any { it.isBlank() || it.length > WatchLimits.MAX_EXCEPTION_TEXT || WatchNormalizer.tokens(it).isEmpty() }) {
        return WatchEntryProblem.BadException
    }
    if ((note?.length ?: 0) > WatchLimits.MAX_NOTE) return WatchEntryProblem.NoteTooLong
    when (kind) {
        EntryKind.Domain -> if (WatchNormalizer.domainOf(trimmed) == null) return WatchEntryProblem.BadDomain
        EntryKind.Word, EntryKind.Phrase -> {
            val tokens = WatchNormalizer.tokens(trimmed)
            when (kind) {
                EntryKind.Word -> {
                    if (tokens.size != 1) return WatchEntryProblem.NotOneWord
                    if (tokens[0].length < WatchLimits.MIN_TEXT) return WatchEntryProblem.BadTextLength
                }
                else -> if (tokens.size < 2 || tokens.size > WatchLimits.MAX_PHRASE_WORDS) return WatchEntryProblem.PhraseWordCount
            }
            if (match == MatchMode.Contains && tokens.sumOf { it.length } < WatchLimits.MIN_CONTAINS_LETTERS) {
                return WatchEntryProblem.ContainsTooShort
            }
        }
    }
    return null
}

fun stripInvisible(text: String): String = if (text.any { it.category == CharCategory.FORMAT }) text.filterNot { it.category == CharCategory.FORMAT } else text

fun foldForWatch(text: String): String = WatchNormalizer.normalize(text)

fun WatchEntry.withoutInvisible(): WatchEntry = copy(
    text = stripInvisible(text).trim(),
    exceptions = exceptions.map { stripInvisible(it).trim() },
    note = note?.let { stripInvisible(it).trim() }?.ifEmpty { null },
)

data class WatchMergeResult(val list: WatchList, val added: Int, val duplicates: Int, val overLimit: Int)

fun mergeImported(existing: WatchList, imported: List<WatchEntry>, newId: () -> String): WatchMergeResult {
    val entries = existing.entries.toMutableList()
    val usedIds = entries.mapTo(HashSet()) { it.id }
    val seen = entries.mapTo(HashSet()) { identityOf(it) }
    var added = 0
    var duplicates = 0
    var overLimit = 0
    for (candidate in imported) {
        if (!seen.add(identityOf(candidate))) {
            duplicates++
            continue
        }
        if (entries.size >= WatchLimits.MAX_ENTRIES) {
            overLimit++
            continue
        }
        var id = candidate.id
        while (id in usedIds) id = newId()
        usedIds += id
        entries += candidate.copy(id = id)
        added++
    }
    return WatchMergeResult(existing.copy(entries = entries), added, duplicates, overLimit)
}

private fun identityOf(entry: WatchEntry): String =
    "${entry.kind}|${entry.match}|${WatchNormalizer.tokens(entry.text).joinToString(" ")}"
