package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.AuthMode
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.RankLadder
import pl.hejtownik.core.model.Tag
import pl.hejtownik.core.model.TINDER_MIN_RANK_EXCLUSIVE
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.words.SensitiveTags
import pl.hejtownik.core.words.SensitiveWords
import pl.hejtownik.core.words.WordFolding
import pl.hejtownik.core.words.WordProfile
import pl.hejtownik.core.words.WordProfileBuilder
import pl.hejtownik.core.words.WordSimilarity
import pl.hejtownik.core.words.WordTokenizer
import kotlin.random.Random

data class ContentFlags(val showNsfw: Boolean? = null, val showControversial: Boolean? = null, val showWarContent: Boolean? = null)

class WordRead<out T>(val value: T, val stop: Stop? = null, val error: ApiError? = null) {
    val complete: Boolean get() = stop == null && error == null
    override fun toString(): String = "WordRead(complete=$complete)"
}

class OwnWords(val profile: WordProfile, val topTags: List<String>, val communities: List<String>, val coldStart: Boolean) {
    override fun toString(): String = "OwnWords(profile=$profile, coldStart=$coldStart)"
}

class Candidate(val username: String, val rank: String, val avatarUrl: String?, val sample: WordProfile) {
    override fun toString(): String = "Candidate(sample=$sample)"
}

class Harvest(
    val candidates: List<Candidate>,
    val names: Set<String>,
    val authorsSeen: Int,
    val authorsWithKnownRank: Int,
) {
    val ranksRecognised: Boolean
        get() = authorsSeen < RANKS_CHECK_MIN_AUTHORS || authorsWithKnownRank * 2 >= authorsSeen

    override fun toString(): String = "Harvest(candidates=${candidates.size}, seen=$authorsSeen)"

    companion object {
        const val RANKS_CHECK_MIN_AUTHORS = 20
    }
}

class LatestPost(val slug: String, val title: String, val createdAtMillis: Long, val tags: List<String>) {
    override fun toString(): String = "LatestPost"
}

class Refined(val profile: WordProfile, val latest: List<LatestPost>) {
    override fun toString(): String = "Refined(profile=$profile)"
}

interface WordMatchRepository {
    fun beginRun()

    suspend fun cooldownUntilMillis(): Long?

    suspend fun cooldownReason(): StopReason? = null

    suspend fun cooldownCause(): RefusalCause? = null

    suspend fun ownWords(viewer: String, excluded: Set<String>, flags: ContentFlags): WordRead<OwnWords>

    suspend fun harvest(viewer: String, own: OwnWords?, localBlocked: Set<String>, flags: ContentFlags, force: Boolean = false): WordRead<Harvest>

    suspend fun refine(username: String, viewer: String, knownNames: Set<String>, flags: ContentFlags): WordRead<Refined?>

    suspend fun latestPosts(username: String, flags: ContentFlags): WordRead<List<LatestPost>>
}

internal class HejtoWordMatchRepository(
    private val api: HejtoApi,
    limits: LimitsStore,
    now: () -> Long,
    random: Random = Random.Default,
    pause: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
) : WordMatchRepository {

    private val gate = WordRequestGate(api, limits, now, random, pause)

    override fun beginRun() = gate.beginRun()

    override suspend fun cooldownUntilMillis(): Long? = gate.cooldownUntil()

    override suspend fun cooldownReason(): StopReason? = gate.cooldownReason()

    override suspend fun cooldownCause(): RefusalCause? = gate.cooldownCause()

    override suspend fun ownWords(viewer: String, excluded: Set<String>, flags: ContentFlags): WordRead<OwnWords> {
        val me = cleanUsernameOrNull(viewer)?.takeIf { it == viewer } ?: return WordRead(emptyOwn(), error = ApiError.Validation("not a username"))
        val builder = WordProfileBuilder(WordTokenizer(listOf(me)), excludedStems = excluded)
        val tagCounts = HashMap<String, Int>()
        val communityCounts = HashMap<String, Int>()
        var stop: Stop? = null
        var error: ApiError? = null

        fun finish(coldStart: Boolean) = WordRead(
            OwnWords(
                builder.build(WordProfileBuilder.VIEWER_STEMS, 1, WordProfileBuilder.VIEWER_DOC_SHARE),
                topNames(tagCounts, 3) { isSafeName(it) },
                topNames(communityCounts, 2) { isSafeName(it) },
                coldStart,
            ),
            stop,
            error,
        )

        for (page in 1..WordMatchLimits.OWN_POST_PAGES) {
            val query = FeedQuery(users = listOf(me), pageSize = 50, page = page).withFlags(flags).toQueryParameters()
            val result = readPage(gate.page("/posts", query, Post.serializer()))
            if (result.failed) {
                stop = result.stop
                error = result.error
                return finish(false)
            }
            val posts = result.page ?: break
            for (post in posts.items) {
                if (post.isDeleted || !acceptable(post)) continue
                builder.addDocument(postText(post), post.tags.map { it.name }, flagged = false)
                post.tags.forEach { tag -> if (!SensitiveTags.isSensitive(tag.name)) tagCounts[tag.name] = (tagCounts[tag.name] ?: 0) + 1 }
                post.community?.let { communityCounts[it.slug] = (communityCounts[it.slug] ?: 0) + 1 }
            }
            if (!posts.hasNext || posts.items.isEmpty()) break
        }
        for (page in 1..WordMatchLimits.OWN_COMMENT_PAGES) {
            val query = listOf("author" to me, "orderDir" to "desc", "page" to page.toString(), "limit" to "50")
            val result = readPage(gate.page("/post-comments", query, Comment.serializer()))
            if (result.failed) {
                stop = result.stop
                error = result.error
                return finish(false)
            }
            val comments = result.page ?: break
            for (comment in comments.items) if (acceptable(comment)) builder.addDocument(comment.contentPlain)
            if (!comments.hasNext || comments.items.isEmpty()) break
        }
        val profile = builder.build(WordProfileBuilder.VIEWER_STEMS, 1, WordProfileBuilder.VIEWER_DOC_SHARE)
        if (WordSimilarity.viewerHasEnoughText(profile)) return finish(false)



        val followed = readPage(gate.page("/tags", listOf("followed" to "1", "page" to "1", "limit" to "50"), Tag.serializer(), AuthMode.Required, optional = true))
        if (followed.failed && !followed.optionalSkip) {
            stop = followed.stop
            error = followed.error
            return finish(true)
        }
        followed.page?.let { page -> builder.addTags(page.items.map { it.name }, FOLLOWED_TAG_WEIGHT) }
        val likedQuery = FeedQuery(likedBy = me, pageSize = 50).withFlags(flags).toQueryParameters()
        val liked = readPage(gate.page("/posts", likedQuery, Post.serializer(), optional = true))
        if (liked.failed && !liked.optionalSkip) {
            stop = liked.stop
            error = liked.error
            return finish(true)
        }
        liked.page?.items?.forEach { post ->
            if (!post.isDeleted && acceptable(post)) builder.addDocument(postText(post), post.tags.map { it.name }, perStemCap = 1)
        }
        return finish(true)
    }

    override suspend fun harvest(viewer: String, own: OwnWords?, localBlocked: Set<String>, flags: ContentFlags, force: Boolean): WordRead<Harvest> {
        if (!force && gate.harvestedRecently()) return WordRead(Harvest(emptyList(), emptySet(), 0, 0))
        val me = viewer.lowercase()
        val blocked = HashSet<String>(localBlocked.map { it.lowercase() })
        val collector = Collector(me, blocked, WordTokenizer(listOf(viewer)))

        fun result(stop: Stop?, error: ApiError?) = WordRead(collector.harvest(), stop, error)


        for (page in 1..BLOCK_PAGES) {
            val query = listOf("blocked" to "1", "page" to page.toString(), "limit" to "50")
            val r = readPage(gate.page("/users", query, UserSummary.serializer(), AuthMode.Required, optional = true))

            if (r.failed && r.optionalSkip) break
            if (r.failed) return result(r.stop, r.error)
            val p = r.page ?: break
            p.items.forEach { name -> cleanUsernameOrNull(name.username)?.let { blocked += it.lowercase() } }
            if (!p.hasNext || p.items.isEmpty()) break
        }

        suspend fun posts(query: FeedQuery, optional: Boolean = false): WordRead<Unit>? {
            val r = readPage(gate.page("/posts", query.withFlags(flags).toQueryParameters(), Post.serializer(), optional = optional))
            if (r.failed && optional && r.optionalSkip) return null
            if (r.failed) return WordRead(Unit, r.stop, r.error)
            r.page?.items?.forEach { post -> collector.see(post.author, if (post.isDeleted) null else postText(post), post.tags.map { it.name }, !acceptable(post)) }
            return null
        }

        for (page in 1..HOT_PAGES) posts(FeedQuery(sort = FeedSort.Hot, period = Period.Week, pageSize = 20, page = page))?.let { return result(it.stop, it.error) }


        for (page in 1..COMMENT_PAGES) {
            if (gate.topCommentsSkipped()) break
            val query = listOf("orderBy" to "c.numLikes", "orderDir" to "desc", "page" to page.toString(), "limit" to "50")
            val r = readPage(gate.page("/post-comments", query, Comment.serializer(), optional = true))
            if (r.failed && r.optionalSkip) {
                if (r.error is ApiError.Forbidden) gate.skipTopComments()
                break
            }
            if (r.failed) return result(r.stop, r.error)
            val p = r.page ?: break
            p.items.forEach { c -> collector.see(c.author, c.contentPlain, emptyList(), !acceptable(c)) }
            if (!p.hasNext || p.items.isEmpty()) break
        }

        for (tag in own?.topTags.orEmpty().take(3)) {
            posts(FeedQuery(tags = listOf(tag), period = Period.Month, sort = FeedSort.Hot, pageSize = 20), optional = true)?.let { return result(it.stop, it.error) }
        }
        for (slug in own?.communities.orEmpty().take(2)) {
            posts(FeedQuery(community = slug, pageSize = 20), optional = true)?.let { return result(it.stop, it.error) }
        }


        var directoryOrder = true
        var page = 1
        while (page <= DIRECTORY_PAGES) {
            val query = buildList {
                if (directoryOrder) add("orderBy" to "u.numFollows")
                add("orderDir" to "desc")
                add("page" to page.toString())
                add("limit" to "50")
            }
            val r = readPage(gate.page("/users", query, UserProfile.serializer()))
            if (r.error is ApiError.Validation && directoryOrder) {
                directoryOrder = false
                continue
            }
            page++
            if (r.skippable) break
            if (r.failed) return result(r.stop, r.error)
            val p = r.page ?: break
            if (p.items.isEmpty()) break
            p.items.forEach { u -> collector.see(UserSummary(username = u.username, avatar = u.avatar, rank = u.rank, status = u.status), null, emptyList(), false) }
        }
        gate.markHarvested()
        return result(null, null)
    }

    override suspend fun refine(username: String, viewer: String, knownNames: Set<String>, flags: ContentFlags): WordRead<Refined?> {
        val name = cleanUsernameOrNull(username)?.takeIf { it == username } ?: return WordRead(null)
        val builder = WordProfileBuilder(WordTokenizer(knownNames + viewer + name))
        val latest = ArrayList<LatestPost>()
        val postsQuery = FeedQuery(users = listOf(name), pageSize = WordMatchLimits.PROFILE_POSTS).withFlags(flags).toQueryParameters()
        val posts = readPage(gate.page("/posts", postsQuery, Post.serializer(), refusalEndsRun = false))
        if (posts.dropCandidate) return WordRead(null)
        if (posts.failed) return WordRead(null, posts.stop, posts.error)
        posts.page?.items?.forEach { post ->
            if (post.isDeleted || !acceptable(post)) return@forEach
            builder.addDocument(postText(post), post.tags.map { it.name })
            if (latest.size < WordMatchLimits.MATCH_POSTS) latest += latestOf(post)
        }
        val commentsQuery = listOf("author" to name, "orderDir" to "desc", "page" to "1", "limit" to WordMatchLimits.PROFILE_COMMENTS.toString())
        val comments = readPage(gate.page("/post-comments", commentsQuery, Comment.serializer(), refusalEndsRun = false))
        if (comments.dropCandidate) return WordRead(null)
        if (comments.failed) return WordRead(null, comments.stop, comments.error)
        comments.page?.items?.forEach { if (acceptable(it)) builder.addDocument(it.contentPlain) }
        return WordRead(Refined(builder.build(WordProfileBuilder.CANDIDATE_STEMS, WordProfileBuilder.CANDIDATE_MIN_COUNT), latest))
    }

    override suspend fun latestPosts(username: String, flags: ContentFlags): WordRead<List<LatestPost>> {
        val name = cleanUsernameOrNull(username)?.takeIf { it == username } ?: return WordRead(emptyList())
        val query = FeedQuery(users = listOf(name), pageSize = WordMatchLimits.MATCH_POSTS).withFlags(flags).toQueryParameters()
        val r = readPage(gate.page("/posts", query, Post.serializer(), refusalEndsRun = false))
        if (r.dropCandidate) return WordRead(emptyList())
        if (r.failed) return WordRead(emptyList(), r.stop, r.error)
        val posts = r.page?.items.orEmpty().filter { !it.isDeleted && acceptable(it) }.take(WordMatchLimits.MATCH_POSTS).map(::latestOf)
        return WordRead(posts)
    }

    private fun latestOf(post: Post) = LatestPost(post.slug, post.title.ifBlank { post.excerpt }, post.createdAt.toEpochMilliseconds(), post.tags.map { it.name }.take(3))

    private fun postText(post: Post): String = (post.title.trim() + ". " + post.contentPlain).trim()

    private fun acceptable(post: Post): Boolean =
        !post.nsfw && !post.controversial && !post.warContent && !post.explicitLanguage && !post.masked && post.tags.none { SensitiveTags.isSensitive(it.name) }

    private fun acceptable(comment: Comment): Boolean = !comment.explicitLanguage && !comment.status.equals("deleted", ignoreCase = true)

    private fun isSafeName(name: String): Boolean {
        val folded = WordFolding.fold(name)
        return !SensitiveTags.isSensitive(name) && !SensitiveWords.isDenied(folded) && cleanTagLike(name)
    }

    private fun cleanTagLike(name: String): Boolean = name.isNotEmpty() && name.length <= 64 && name.all { it.isLetterOrDigit() || it == '_' || it == '-' }

    private fun topNames(counts: Map<String, Int>, n: Int, accept: (String) -> Boolean): List<String> =
        counts.entries.filter { accept(it.key) }.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(n).map { it.key }

    private fun emptyOwn() = OwnWords(WordProfile.Empty, emptyList(), emptyList(), false)

    private fun FeedQuery.withFlags(flags: ContentFlags) =
        copy(showNsfw = flags.showNsfw, showControversial = flags.showControversial, showWarContent = flags.showWarContent)

    private class PageRead<T>(val page: Page<T>?, val stop: Stop?, val error: ApiError?) {
        val dropCandidate: Boolean
            get() = error is ApiError.Forbidden || error is ApiError.NotFound || error is ApiError.Validation

        val optionalSkip: Boolean get() = refused || skippable

        val refused: Boolean get() = error is ApiError.Forbidden || error is ApiError.Unauthorized

        val skippable: Boolean get() = error is ApiError.NotFound || error is ApiError.Validation

        val failed: Boolean get() = stop != null || error != null
    }

    private fun <T> readPage(gated: Gated<Page<T>>): PageRead<T> = when (gated) {
        is Gated.Ok -> PageRead(gated.value, null, null)
        is Gated.Halted -> PageRead(null, gated.stop, null)
        is Gated.Failed -> PageRead(null, null, gated.error)
    }

    private class Collector(val me: String, val blocked: Set<String>, val tokenizer: WordTokenizer) {
        private class Entry(val name: String, val rank: String, val avatar: String?, val builder: WordProfileBuilder)

        private val entries = LinkedHashMap<String, Entry>()
        private val names = HashSet<String>()
        private val seen = HashSet<String>()
        private var known = 0

        fun see(author: UserSummary, text: String?, tags: List<String>, flagged: Boolean) {
            val name = cleanUsernameOrNull(author.username)?.takeIf { it == author.username } ?: return
            val key = name.lowercase()
            names += key
            if (seen.add(key) && RankLadder.indexOf(author.rank) != null) known++
            if (key == me || key in blocked) return
            if (author.status != null && !author.status.equals("active", ignoreCase = true)) return
            val rank = author.rank?.trim().orEmpty()
            if (!RankLadder.isAbove(rank, TINDER_MIN_RANK_EXCLUSIVE)) return
            val entry = entries.getOrPut(key) {
                Entry(name, rank, author.avatar?.smallest()?.takeIf { isHejtoHttpsUrl(it) }, WordProfileBuilder(tokenizer))
            }
            if (text != null && !flagged) entry.builder.addDocument(text, tags)
        }

        fun harvest(): Harvest = Harvest(
            candidates = entries.values.filter { it.name.lowercase() !in blocked }.map {
                Candidate(it.name, it.rank, it.avatar, it.builder.build(WordProfileBuilder.CANDIDATE_STEMS, 1))
            },
            names = names,
            authorsSeen = seen.size,
            authorsWithKnownRank = known,
        )
    }

    private companion object {
        const val BLOCK_PAGES = 3
        const val HOT_PAGES = 2
        const val COMMENT_PAGES = 2
        const val DIRECTORY_PAGES = 3
        const val FOLLOWED_TAG_WEIGHT = 3
    }
}

fun wordMatchRepository(api: HejtoApi, limits: LimitsStore, now: () -> Long, random: Random = Random.Default): WordMatchRepository =
    HejtoWordMatchRepository(api, limits, now, random)
