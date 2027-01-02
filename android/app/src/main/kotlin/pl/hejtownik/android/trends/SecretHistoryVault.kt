package pl.hejtownik.android.trends

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.android.commandcenter.HistoryGeneration
import pl.hejtownik.android.commandcenter.HistoryVault
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.livewatch.HistorySnapshot
import pl.hejtownik.core.livewatch.LiveHistoryCodec

fun interface CommandCenterDataEraser {
    suspend fun erase()
}

class SecretHistoryVault(private val secrets: SecretStore, private val legacy: SecretStore? = null) : HistoryVault, CommandCenterDataEraser {
    private val lock = Mutex()
    private var migrated = false
    private val state = MutableStateFlow(HistoryGeneration(0, 0))

    override val generation: StateFlow<HistoryGeneration> = state.asStateFlow()

    override val persists: Boolean = true

    override suspend fun load(): HistorySnapshot? = lock.withLock {
        migrateOnce()
        secrets.read(KEY)?.let { LiveHistoryCodec.decode(it) }
    }

    private suspend fun migrateOnce() {
        if (migrated) return
        val old = legacy?.takeIf { it !== secrets } ?: return
        val value = old.read(LEGACY_KEY)
        if (value != null) {
            if (secrets.read(KEY) == null) {
                secrets.write(KEY, value)
                if (secrets.read(KEY) != value) return
            }
            old.remove(LEGACY_KEY)
        }
        migrated = true
    }

    override suspend fun save(snapshot: HistorySnapshot, generation: HistoryGeneration): Boolean = lock.withLock {
        if (state.value != generation) return@withLock true

        val text = LiveHistoryCodec.encode(snapshot).takeIf { it.length <= MAX_CHARS }
            ?: LiveHistoryCodec.encode(snapshot.withoutLabels()).takeIf { it.length <= MAX_CHARS }
            ?: return@withLock false
        migrateOnce()
        secrets.write(KEY, text)
        true
    }

    suspend fun wipe() {
        state.update { it.copy(wipes = it.wipes + 1) }
        lock.withLock { removeAll() }
    }

    suspend fun endAccount() {
        state.update { HistoryGeneration(it.wipes + 1, it.accounts + 1) }
        lock.withLock { removeAll() }
    }

    override suspend fun erase() = wipe()

    private suspend fun removeAll() {
        secrets.remove(KEY)
        legacy?.remove(LEGACY_KEY)
    }

    companion object {
        const val KEY = "history"

        const val LEGACY_KEY = "commandcenter.history"
        const val MAX_CHARS = 600_000
    }
}
