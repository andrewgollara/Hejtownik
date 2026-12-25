package pl.hejtownik.android.route

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteState
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.EmptyCoroutineContext

class TorModuleManager(
    private val inventory: TorModuleInventory?,
    private val installer: TorModuleInstaller?,
    private val scope: CoroutineScope,
    private val policy: RoutePolicy = RoutePolicy.Off,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val settleTimeoutMillis: Long = 15_000,
) {
    private val enabled = inventory != null && installer != null
    private val downloading = AtomicBoolean(false)

    private val downloadsEnded = AtomicInteger(0)
    private val mutableState = MutableStateFlow<TorModuleState>(if (enabled) TorModuleState.Checking else TorModuleState.Hidden)
    private val mutableAsk = MutableStateFlow(false)

    val state: StateFlow<TorModuleState> get() = mutableState

    val askRemoval: StateFlow<Boolean> get() = mutableAsk

    init {

        if (enabled) {
            scope.launch {
                var last = policy.mode
                policy.view().collect { view ->
                    if (last == RouteMode.Tor && view.mode != RouteMode.Tor) onTorTurnedOff()
                    last = view.mode
                }
            }
        }
    }

    fun refresh() {
        if (!enabled) return
        scope.launch(io) { settle() }
    }

    private fun settle() {
        val generation = downloadsEnded.get()
        val now = computeState()

        if (downloadsEnded.get() != generation) return
        mutableState.update { if (it is TorModuleState.Downloading) it else now }
    }

    private fun computeState(): TorModuleState {
        val inventory = inventory ?: return TorModuleState.Hidden
        val size = inventory.pinnedSize ?: return TorModuleState.UnsupportedPhone
        return when (inventory.inspect()) {
            TorModuleOnDisk.UnsupportedPhone -> TorModuleState.UnsupportedPhone
            TorModuleOnDisk.Absent -> TorModuleState.NotInstalled(size)
            TorModuleOnDisk.Present -> TorModuleState.Installed(size)
            TorModuleOnDisk.Outdated -> TorModuleState.Outdated(size)
            TorModuleOnDisk.Damaged -> TorModuleState.Damaged(size)
        }
    }

    fun download() {
        val installer = installer ?: return
        val inventory = inventory ?: return

        if (policy.mode == RouteMode.WireGuard) return
        when (mutableState.value) {
            is TorModuleState.NotInstalled, is TorModuleState.Outdated, is TorModuleState.Damaged, is TorModuleState.Failed -> Unit
            else -> return
        }
        val size = inventory.pinnedSize ?: return
        if (!downloading.compareAndSet(false, true)) return
        mutableState.value = TorModuleState.Downloading(0, size)
        scope.launch(io) {
            val outcome = try {
                installer.install { read, total -> mutableState.update { if (it is TorModuleState.Downloading) TorModuleState.Downloading(read, total) else it } }
            } catch (e: CancellationException) {
                downloading.set(false)
                throw e
            } catch (_: Exception) {
                TorInstallOutcome.Failed(TorInstallFailure.NetworkFailed)
            }
            downloadsEnded.incrementAndGet()
            downloading.set(false)
            when (outcome) {
                is TorInstallOutcome.Failed -> mutableState.value = TorModuleState.Failed(outcome.why, size)
                TorInstallOutcome.UnsupportedPhone -> mutableState.value = TorModuleState.UnsupportedPhone
                TorInstallOutcome.Installed, TorInstallOutcome.Cancelled, TorInstallOutcome.Busy -> mutableState.value = computeState()
            }
        }
    }

    fun cancel() {
        if (mutableState.value is TorModuleState.Downloading) installer?.cancel()
    }

    fun remove() {
        if (!enabled) return
        mutableAsk.value = false
        if (mutableState.value is TorModuleState.Downloading) return
        scope.launch(io) {
            val switching = RouteState.Blocked(RouteBlock.Switching)
            if (policy.mode == RouteMode.Tor && policy.state.value != switching) return@launch
            val settled = withTimeoutOrNull(settleTimeoutMillis) {
                policy.view().first { it.mode != RouteMode.Tor && it.state != switching }
            }
            if (settled == null) return@launch

            if (downloading.get()) return@launch
            inventory?.removeAll()

            mutableAsk.value = false
            settle()
        }
    }

    fun keepModule() {
        mutableAsk.value = false
    }

    private suspend fun onTorTurnedOff() {
        val inventory = inventory ?: return
        val onDisk = withContext(io) { inventory.inspect() }
        if (onDisk == TorModuleOnDisk.Present || onDisk == TorModuleOnDisk.Outdated || onDisk == TorModuleOnDisk.Damaged) mutableAsk.value = true
    }

    companion object {
        fun none(): TorModuleManager = TorModuleManager(null, null, CoroutineScope(EmptyCoroutineContext))
    }
}
