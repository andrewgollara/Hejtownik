package pl.hejtownik.android.tinder

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.core.repo.CachedCandidate
import pl.hejtownik.core.repo.CachedViewer
import pl.hejtownik.core.repo.CachedWords

class ActiveOnlyWordCache(private val inner: WordCacheStore, private val active: () -> Boolean) : WordCacheStore {
    private val lock = Mutex()

    override suspend fun load(nowMillis: Long): CachedWords = inner.load(nowMillis)

    override suspend fun saveViewer(viewer: CachedViewer) = lock.withLock { if (active()) inner.saveViewer(viewer) }

    override suspend fun saveCandidates(candidates: List<CachedCandidate>) = lock.withLock { if (active()) inner.saveCandidates(candidates) }

    override suspend fun remove(username: String) = lock.withLock { inner.remove(username) }

    override suspend fun clear() = lock.withLock { inner.clear() }

    override suspend fun isEmpty(): Boolean = inner.isEmpty()
}
