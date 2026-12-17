package pl.hejtownik.core.repo

import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.words.DeckRanker
import pl.hejtownik.core.words.StemCount
import pl.hejtownik.core.words.WordMatch
import pl.hejtownik.core.words.WordPool
import pl.hejtownik.core.words.WordProfile
import pl.hejtownik.core.words.WordSimilarity
import kotlin.random.Random

class CachedViewer(
    val profile: WordProfile,
    val builtAtMillis: Long,
    val coldStart: Boolean,
    val topTags: List<String>,
    val communities: List<String>,
) {
    override fun toString(): String = "CachedViewer(profile=$profile)"
}

class CachedCandidate(
    val username: String,
    val rank: String,
    val avatarUrl: String?,
    val refinedAtMillis: Long,
    val tokens: Int,
    val stems: Map<String, StemCount>,
) {
    override fun toString(): String = "CachedCandidate(stems=${stems.size})"
}

class CachedWords(val viewer: CachedViewer?, val candidates: List<CachedCandidate>) {
    override fun toString(): String = "CachedWords(candidates=${candidates.size})"
}

interface WordCache {
    suspend fun load(nowMillis: Long): CachedWords
    suspend fun saveViewer(viewer: CachedViewer)
    suspend fun saveCandidates(candidates: List<CachedCandidate>)
    suspend fun remove(username: String)
}

class MemoryWordCache(var viewer: CachedViewer? = null, candidates: List<CachedCandidate> = emptyList()) : WordCache {
    val candidates = LinkedHashMap<String, CachedCandidate>().apply { candidates.forEach { put(it.username.lowercase(), it) } }
    override suspend fun load(nowMillis: Long): CachedWords {
        val v = viewer?.takeIf { nowMillis - it.builtAtMillis <= WordMatchLimits.VIEWER_TTL_MILLIS }
        val c = candidates.values.filter { nowMillis - it.refinedAtMillis <= WordMatchLimits.CANDIDATE_TTL_MILLIS }
        return CachedWords(v, c)
    }
    override suspend fun saveViewer(viewer: CachedViewer) {
        this.viewer = viewer
    }
    override suspend fun saveCandidates(candidates: List<CachedCandidate>) {
        candidates.forEach { this.candidates[it.username.lowercase()] = it }
        while (this.candidates.size > WordMatchLimits.MAX_CANDIDATES) {
            val oldest = this.candidates.values.minByOrNull { it.refinedAtMillis } ?: break
            this.candidates.remove(oldest.username.lowercase())
        }
    }
    override suspend fun remove(username: String) {
        candidates.remove(username.lowercase())
    }

    fun clear() {
        viewer = null
        candidates.clear()
    }
}

enum class SessionStep { ReadingOwn, Searching, Comparing }

enum class SessionState {
    Ready,

    NoWords,

    RanksNotRecognised,

    NoViewer,
}

class SessionOutcome(val state: SessionState, val stop: Stop? = null, val error: ApiError? = null) {
    override fun toString(): String = "SessionOutcome($state)"
}

class OpenParams(
    val viewer: String,
    val excludedStems: Set<String> = emptySet(),
    val blocked: Set<String> = emptySet(),
    val flags: ContentFlags = ContentFlags(),
    val refreshOwn: Boolean = false,
)

class CandidateInfo(val username: String, val rank: String, val avatarUrl: String?)

class WordMatchSession(
    private val repository: WordMatchRepository,
    private val cache: WordCache,
    private val now: () -> Long,
    private val random: Random = Random.Default,
) {
    private class Entry(
        val info: CandidateInfo,
        var profile: WordProfile,
        val refinedAt: Long,
        val enough: Boolean,
        val latest: List<LatestPost>,
        val order: Int,
    )

    private var params: OpenParams? = null
    private var viewer: WordProfile? = null
    private var viewerCold = false
    private var ownTags: List<String> = emptyList()
    private val pool = LinkedHashMap<String, Entry>()
    private val dropped = HashSet<String>()
    private var queue = ArrayDeque<Candidate>()
    private var names: Set<String> = emptySet()
    private var refinedThisRun = 0
    private var unsaved = ArrayList<String>()
    private var nextOrder = 0

    val coldStart: Boolean get() = viewerCold

    val poolExhausted: Boolean get() = queue.isEmpty()

    val readCount: Int get() = pool.values.count { it.enough }

    suspend fun open(params: OpenParams, progress: (SessionStep, Int) -> Unit = { _, _ -> }): SessionOutcome {
        this.params = params
        repository.beginRun()
        pool.clear()
        dropped.clear()
        queue = ArrayDeque()
        refinedThisRun = 0
        unsaved = ArrayList()
        nextOrder = 0
        val cached = cache.load(now())
        for (c in cached.candidates) pool[c.username.lowercase()] = c.toEntry()
        var stop: Stop? = null
        var error: ApiError? = null

        val fromCache = cached.viewer?.takeUnless { params.refreshOwn }
        var own: OwnWords? = null
        if (fromCache != null) {
            viewer = fromCache.profile
            viewerCold = fromCache.coldStart
            ownTags = fromCache.topTags
            own = OwnWords(fromCache.profile, fromCache.topTags, fromCache.communities, fromCache.coldStart)
        } else {
            progress(SessionStep.ReadingOwn, 0)
            val read = repository.ownWords(params.viewer, params.excludedStems, params.flags)
            stop = read.stop
            error = read.error
            if (read.complete) {
                own = read.value
                viewer = own.profile
                viewerCold = own.coldStart
                ownTags = own.topTags
                cache.saveViewer(CachedViewer(own.profile, now(), own.coldStart, own.topTags, own.communities))
            } else {
                viewer = cached.viewer?.profile
                viewerCold = cached.viewer?.coldStart ?: false
                own = cached.viewer?.let { OwnWords(it.profile, it.topTags, it.communities, it.coldStart) }
            }
        }
        if (viewer == null) return SessionOutcome(SessionState.NoViewer, stop, error)

        progress(SessionStep.Searching, 0)
        val harvest = repository.harvest(params.viewer, own, params.blocked, params.flags, force = pool.isEmpty())
        if (harvest.stop != null) stop = harvest.stop
        if (harvest.error != null) error = harvest.error
        names = harvest.value.names
        if (!harvest.value.ranksRecognised) return SessionOutcome(SessionState.RanksNotRecognised, stop, error)
        val fresh = harvest.value.candidates.filter { it.username.lowercase() !in pool }
        queue = ArrayDeque(order(fresh))
        val more = refineMore(WordMatchLimits.LOOKAHEAD, progress)
        val state = if (WordSimilarity.viewerHasEnoughText(viewer!!)) SessionState.Ready else SessionState.NoWords
        return SessionOutcome(state, more.stop ?: stop, more.error ?: error)
    }

    suspend fun refineMore(count: Int = WordMatchLimits.LOOKAHEAD, progress: (SessionStep, Int) -> Unit = { _, _ -> }): SessionOutcome {
        val p = params ?: return SessionOutcome(SessionState.NoViewer)
        var read = 0
        var stop: Stop? = null
        var error: ApiError? = null
        while (read < count && queue.isNotEmpty() && refinedThisRun < WordMatchLimits.SHORTLIST_PER_RUN) {
            val candidate = queue.first()
            progress(SessionStep.Comparing, refinedThisRun)
            val result = repository.refine(candidate.username, p.viewer, names, p.flags)
            if (result.stop != null || result.error != null) {
                stop = result.stop
                error = result.error
                break
            }
            queue.removeFirst()
            val refined = result.value
            if (refined == null) {
                dropped += candidate.username.lowercase()
                continue
            }
            read++
            refinedThisRun++
            val enough = WordSimilarity.candidateHasEnoughText(refined.profile)
            pool[candidate.username.lowercase()] = Entry(
                CandidateInfo(candidate.username, candidate.rank, candidate.avatarUrl), refined.profile, now(), enough, refined.latest, nextOrder++,
            )
            unsaved += candidate.username.lowercase()
            if (unsaved.size >= SAVE_GROUP) persist()
        }
        persist()
        return SessionOutcome(if (viewer?.let { WordSimilarity.viewerHasEnoughText(it) } == true) SessionState.Ready else SessionState.NoWords, stop, error)
    }

    suspend fun searchFurther(progress: (SessionStep, Int) -> Unit = { _, _ -> }): SessionOutcome {
        val p = params ?: return SessionOutcome(SessionState.NoViewer)
        repository.beginRun()
        refinedThisRun = 0
        progress(SessionStep.Searching, 0)
        val harvest = repository.harvest(p.viewer, viewer?.let { OwnWords(it, ownTags, emptyList(), viewerCold) }, p.blocked, p.flags, force = true)
        names = harvest.value.names
        val fresh = harvest.value.candidates.filter { it.username.lowercase() !in pool && it.username.lowercase() !in dropped }
        queue = ArrayDeque(order(fresh))
        val more = refineMore(WordMatchLimits.LOOKAHEAD, progress)
        return SessionOutcome(more.state, harvest.stop ?: more.stop, harvest.error ?: more.error)
    }

    fun deck(served: List<String> = emptyList(), pinned: String? = null): List<WordMatch> {
        val mine = viewer ?: return emptyList()
        val ready = pool.filter { it.value.enough && it.key !in dropped }
        if (ready.isEmpty()) return emptyList()
        val matches = if (WordSimilarity.viewerHasEnoughText(mine)) {
            val wp = WordPool(mine, ready.values.map { it.profile })
            ready.values.mapNotNull { entry -> WordSimilarity.compare(entry.info.username, mine, entry.profile, wp) }
        } else {
            ready.values.sortedBy { it.order }.mapIndexed { index, entry ->
                WordMatch(entry.info.username, 1.0 - index * ACTIVITY_STEP, null, emptyList(), emptyList())
            }
        }
        val history = served.mapNotNull { id -> matches.firstOrNull { it.id.equals(id, ignoreCase = true) } }
        return DeckRanker.order(matches.filter { m -> served.none { it.equals(m.id, ignoreCase = true) } }, history, pinned)
    }

    fun info(username: String): CandidateInfo? = pool[username.lowercase()]?.info

    fun latest(username: String): List<LatestPost> = pool[username.lowercase()]?.latest.orEmpty()

    suspend fun forget(username: String) {
        val key = username.lowercase()
        pool.remove(key)
        dropped += key
        queue.removeAll { it.username.lowercase() == key }
        cache.remove(username)
    }

    private suspend fun persist() {
        if (unsaved.isEmpty()) return
        val mine = viewer ?: return
        val wp = WordPool(mine, pool.values.map { it.profile })
        val batch = unsaved.mapNotNull { key ->
            pool[key]?.let { entry ->
                CachedCandidate(
                    entry.info.username,
                    entry.info.rank,
                    entry.info.avatarUrl,
                    entry.refinedAt,
                    entry.profile.tokenTotal,
                    if (entry.enough) wp.forStorage(entry.profile.stems) else emptyMap(),
                )
            }
        }
        unsaved = ArrayList()
        cache.saveCandidates(batch)
    }

    private fun order(candidates: List<Candidate>): List<Candidate> {
        val mine = viewer
        if (mine == null || !WordSimilarity.viewerHasEnoughText(mine)) return candidates
        val wp = WordPool(mine, candidates.map { it.sample })
        val (scored, unscored) = candidates.partition { it.sample.tokenTotal >= STAGE_A_MIN_TOKENS }
        val ranked = scored.sortedWith(compareByDescending<Candidate> { WordSimilarity.sampleScore(mine, it.sample, wp) }.thenBy { it.username })
        val explorers = unscored.shuffled(random).take(WordMatchLimits.EXPLORATION_SLOTS)
        val rest = unscored.filter { it !in explorers }
        val out = ArrayList<Candidate>(candidates.size)
        out += ranked
        explorers.forEachIndexed { i, c -> out.add(minOf(EXPLORER_FIRST + i * EXPLORER_GAP, out.size), c) }
        return out + rest
    }

    private fun CachedCandidate.toEntry() = Entry(
        CandidateInfo(username, rank, avatarUrl),
        WordProfile(stems, tokens, 0),
        refinedAtMillis,
        tokens >= WordSimilarity.CANDIDATE_MIN_TOKENS && stems.isNotEmpty(),
        emptyList(),
        nextOrder++,
    )

    private companion object {
        const val SAVE_GROUP = 5
        const val STAGE_A_MIN_TOKENS = 25
        const val EXPLORER_FIRST = 2
        const val EXPLORER_GAP = 3
        const val ACTIVITY_STEP = 0.0001
    }
}
