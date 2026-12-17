package pl.hejtownik.android.tinder

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import pl.hejtownik.android.nav.cleanUsernameOrNull
import pl.hejtownik.core.link.isHejtoHttpsUrl
import pl.hejtownik.core.repo.CachedCandidate
import pl.hejtownik.core.repo.CachedViewer
import pl.hejtownik.core.repo.CachedWords
import pl.hejtownik.core.repo.MemoryWordCache
import pl.hejtownik.core.repo.WordCache
import pl.hejtownik.core.repo.WordMatchLimits
import pl.hejtownik.core.words.DisplayText
import pl.hejtownik.core.words.WordProfile
import pl.hejtownik.core.words.WordProfileBuilder
import pl.hejtownik.core.words.WordProfileCodec

interface WordCacheStore : WordCache {
    suspend fun clear()
    suspend fun isEmpty(): Boolean
}

class MemoryWordCacheStore(private val cache: MemoryWordCache = MemoryWordCache()) : WordCacheStore, WordCache by cache {
    override suspend fun clear() = cache.clear()
    override suspend fun isEmpty(): Boolean = cache.viewer == null && cache.candidates.isEmpty()
}

class DataStoreWordCache(private val dataStore: DataStore<Preferences>) : WordCacheStore {

    override suspend fun load(nowMillis: Long): CachedWords {
        val prefs = try {
            dataStore.data.first()
        } catch (e: IOException) {
            return CachedWords(null, emptyList())
        }
        val viewer = readViewer(prefs)?.takeIf { nowMillis - it.builtAtMillis <= WordMatchLimits.VIEWER_TTL_MILLIS }
        val candidates = prefs.asMap().entries.mapNotNull { (key, value) ->
            if (!key.name.startsWith(CANDIDATE_PREFIX) || value !is String) null else readCandidate(key.name.removePrefix(CANDIDATE_PREFIX), value)
        }
        val fresh = candidates.filter { nowMillis - it.refinedAtMillis <= WordMatchLimits.CANDIDATE_TTL_MILLIS }
        val expired = candidates - fresh.toSet()
        val viewerExpired = prefs[ViewerMeta] != null && viewer == null
        if (expired.isNotEmpty() || viewerExpired) {
            try {
                dataStore.edit { p ->
                    expired.forEach { p.remove(candidateKey(it.username)) }
                    if (viewerExpired) {
                        p.remove(ViewerMeta)
                        p.remove(ViewerStems)
                    }
                }
            } catch (e: IOException) {

            }
        }
        return CachedWords(viewer, fresh)
    }

    override suspend fun saveViewer(viewer: CachedViewer) {
        edit { p ->
            p[ViewerStems] = WordProfileCodec.encode(viewer.profile.stems.entries.take(WordProfileBuilder.VIEWER_STEMS).associate { it.key to it.value })
            p[ViewerMeta] = listOf(viewer.builtAtMillis, if (viewer.coldStart) 1 else 0, viewer.profile.tokenTotal, viewer.topTags.joinToString(","), viewer.communities.joinToString(",")).joinToString("\t")
        }
    }

    override suspend fun saveCandidates(candidates: List<CachedCandidate>) {
        edit { p ->
            for (c in candidates) {
                val name = cleanUsernameOrNull(c.username)?.takeIf { it == c.username } ?: continue
                p[candidateKey(name)] = listOf(
                    DisplayText.sanitize(c.rank, DisplayText.RANK_MAX),
                    c.avatarUrl?.takeIf { isHejtoHttpsUrl(it) }.orEmpty(),
                    c.refinedAtMillis.toString(),
                    c.tokens.toString(),
                ).joinToString("\t") + "\n" + WordProfileCodec.encode(c.stems.entries.take(WordProfileBuilder.CANDIDATE_STEMS).associate { it.key to it.value })
            }
            val all = p.asMap().keys.filter { it.name.startsWith(CANDIDATE_PREFIX) }
            if (all.size > WordMatchLimits.MAX_CANDIDATES) {
                val oldest = all.sortedBy { readCandidate("", p[stringPreferencesKey(it.name)].orEmpty())?.refinedAtMillis ?: 0L }
                oldest.take(all.size - WordMatchLimits.MAX_CANDIDATES).forEach { p.remove(stringPreferencesKey(it.name)) }
            }
        }
    }

    override suspend fun remove(username: String) {
        edit { it.remove(candidateKey(username.lowercase())) }
    }

    override suspend fun clear() {
        withContext(NonCancellable) { edit { it.clear() } }
    }

    override suspend fun isEmpty(): Boolean = try {
        dataStore.data.first().asMap().isEmpty()
    } catch (e: IOException) {
        true
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit(block)
        } catch (e: IOException) {

        }
    }

    private fun readViewer(prefs: Preferences): CachedViewer? {
        val meta = prefs[ViewerMeta]?.split('\t') ?: return null
        if (meta.size != 5) return null
        val builtAt = meta[0].toLongOrNull() ?: return null
        val tokens = meta[2].toIntOrNull()?.coerceAtLeast(0) ?: return null
        val stems = WordProfileCodec.decode(prefs[ViewerStems], WordProfileBuilder.VIEWER_STEMS)
        return CachedViewer(WordProfile(stems, tokens, 0), builtAt, meta[1] == "1", names(meta[3], 3), names(meta[4], 2))
    }

    private fun names(text: String, max: Int) = text.split(',').filter { it.isNotEmpty() && it.length <= 64 && it.all { c -> c.isLetterOrDigit() || c == '_' || c == '-' } }.take(max)

    private fun readCandidate(name: String, text: String): CachedCandidate? {
        val head = text.substringBefore('\n').split('\t')
        if (head.size != 4) return null
        val at = head[2].toLongOrNull() ?: return null
        val tokens = head[3].toIntOrNull()?.coerceAtLeast(0) ?: return null
        val stems = WordProfileCodec.decode(text.substringAfter('\n', ""), WordProfileBuilder.CANDIDATE_STEMS).filterValues { it.count >= WordProfileBuilder.CANDIDATE_MIN_COUNT }
        return CachedCandidate(name, DisplayText.sanitize(head[0], DisplayText.RANK_MAX), head[1].takeIf { it.isNotEmpty() && isHejtoHttpsUrl(it) }, at, tokens, stems)
    }

    companion object {
        internal const val FILE = "hejtownik_tinder_words"
        private const val CANDIDATE_PREFIX = "p:"
        private val ViewerStems = stringPreferencesKey("viewer")
        private val ViewerMeta = stringPreferencesKey("viewer_meta")

        private fun candidateKey(name: String) = stringPreferencesKey(CANDIDATE_PREFIX + name.lowercase())

        fun open(context: Context, scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)): DataStoreWordCache {
            val appContext = context.applicationContext
            return DataStoreWordCache(DataStoreTinderStore.tinderDataStore(scope) { appContext.preferencesDataStoreFile(FILE) })
        }
    }
}
