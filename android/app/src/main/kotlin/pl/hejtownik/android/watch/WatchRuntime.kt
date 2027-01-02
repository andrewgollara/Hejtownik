package pl.hejtownik.android.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.commandcenter.CommandCenterGate
import pl.hejtownik.core.watch.WatchList
import pl.hejtownik.core.watch.WatchMatcher
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock

sealed interface WatchState {
    data object Unavailable : WatchState

    data object Loading : WatchState

    data object Unreadable : WatchState

    class Ready(val list: WatchList, val matcher: WatchMatcher, val skipped: Int = 0, val saveFailed: Boolean = false) : WatchState {
        override fun toString(): String = "Ready(redacted)"
    }
}

enum class WatchUpdate { Saved, NotKept, Unavailable }

class WatchRuntime(
    private val store: WatchListStore,
    private val viewer: ViewerStore,
    private val clock: Clock,
    scope: CoroutineScope,
    private val compileContext: CoroutineContext = Dispatchers.Default,
) {
    private val _state = MutableStateFlow<WatchState>(WatchState.Unavailable)
    val state: StateFlow<WatchState> = _state.asStateFlow()

    val matcher: StateFlow<WatchMatcher?> = _state.map { (it as? WatchState.Ready)?.matcher }.stateIn(scope, SharingStarted.Eagerly, null)

    private val lock = Mutex()

    @Volatile
    private var account: String? = null

    val currentAccount: String? get() = account

    @Volatile
    private var generation = 0

    init {
        scope.launch {
            combine(viewer.username, viewer.moderatorLevel) { name, level ->
                name?.trim()?.lowercase()?.takeIf { it.isNotEmpty() && CommandCenterGate.allows(level) }
            }.distinctUntilChanged().collect { switchTo(it) }
        }
    }

    private suspend fun switchTo(next: String?) {
        generation++
        account = next
        _state.value = if (next == null) WatchState.Unavailable else WatchState.Loading
        if (next == null) return
        val mine = generation
        val loaded = lock.withLock { read(next) }
        if (mine == generation) _state.value = loaded
    }

    private suspend fun read(name: String): WatchState = when (val stored = store.load(name)) {
        WatchStored.Missing -> ready(WatchList(), 0, false)
        WatchStored.Unreadable -> WatchState.Unreadable
        is WatchStored.Loaded -> ready(stored.list.pruned(clock.now()), stored.skipped, false)
    }

    private suspend fun ready(list: WatchList, skipped: Int, saveFailed: Boolean): WatchState.Ready =
        WatchState.Ready(list, compile(list), skipped, saveFailed)

    private suspend fun compile(list: WatchList): WatchMatcher = withContext(compileContext) { WatchMatcher.compile(list.entries) }

    suspend fun update(expectedAccount: String? = null, change: (WatchList) -> WatchList): WatchUpdate = lock.withLock {
        val name = account ?: return WatchUpdate.Unavailable
        if (expectedAccount != null && expectedAccount != name) return WatchUpdate.Unavailable
        val current = _state.value as? WatchState.Ready ?: return WatchUpdate.Unavailable
        val mine = generation
        val next = change(current.list).pruned(clock.now())
        val matcher = compile(next)
        val kept = store.save(name, next)
        if (mine != generation) return WatchUpdate.Unavailable
        _state.value = WatchState.Ready(next, matcher, current.skipped, saveFailed = !kept)
        if (kept) WatchUpdate.Saved else WatchUpdate.NotKept
    }

    suspend fun clear(): WatchUpdate = lock.withLock {
        val name = account ?: return WatchUpdate.Unavailable
        val mine = generation
        store.clear(name)
        val empty = ready(WatchList(), 0, false)
        if (mine != generation) return WatchUpdate.Unavailable
        _state.value = empty
        WatchUpdate.Saved
    }

    suspend fun deleteOnLogout() {
        generation++
        lock.withLock {
            val name = (account ?: viewer.username.value)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
            account = null
            _state.value = WatchState.Unavailable
            if (name != null) store.clear(name) else store.clearAll()
        }
    }
}
