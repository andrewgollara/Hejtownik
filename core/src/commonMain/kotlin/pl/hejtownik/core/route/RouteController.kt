package pl.hejtownik.core.route

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

class RouteController(
    initialMode: RouteMode,
    private val persist: (RouteMode) -> Unit = {},
) : RoutePolicy {

    private class Snapshot(
        val mode: RouteMode,
        val state: RouteState,
        val epoch: Int,
        val socksPort: Int?,
        val socksHost: String,
        val switchingTo: RouteMode?,
    )

    private val snapshot = MutableStateFlow(
        Snapshot(
            mode = initialMode,
            state = if (initialMode == RouteMode.Off) RouteState.Off else RouteState.Blocked(RouteBlock.Starting(null)),
            epoch = 0,
            socksPort = null,
            socksHost = RouteProxy.Loopback,
            switchingTo = null,
        ),
    )
    private val publishedState = MutableStateFlow(snapshot.value.state)
    private val publishedEpoch = MutableStateFlow(snapshot.value.epoch)

    override val mode: RouteMode get() = snapshot.value.mode
    override val state: StateFlow<RouteState> get() = publishedState
    override val epoch: StateFlow<Int> get() = publishedEpoch

    override fun check() {
        val now = snapshot.value
        if (now.mode == RouteMode.Off) return
        if (now.state != RouteState.Ready) throw RouteBlockedException(now.state)
    }

    override fun proxyFor(): RouteProxy {
        val now = snapshot.value
        return when {
            now.mode == RouteMode.Off -> RouteProxy.System
            now.state != RouteState.Ready -> closed
            now.mode == RouteMode.WireGuard -> RouteProxy.System
            else -> now.socksPort?.let { RouteProxy.Socks(now.socksHost, it) } ?: closed
        }
    }

    fun beginSwitch(target: RouteMode) {
        var changed = false
        snapshot.update { old ->
            if (target == RouteMode.Off && old.mode == RouteMode.Off) {
                changed = false
                return@update old
            }
            changed = true
            Snapshot(

                mode = if (target == RouteMode.Off) old.mode else target,
                state = RouteState.Blocked(RouteBlock.Switching),
                epoch = old.epoch + 1,
                socksPort = null,
                socksHost = RouteProxy.Loopback,
                switchingTo = target,
            )
        }
        publish()
        if (changed) persistLatest()
    }

    private fun persistLatest() {
        var written: RouteMode? = null
        while (true) {
            val now = snapshot.value
            val want = now.switchingTo ?: now.mode
            if (want == written) return
            persist(want)
            written = want
        }
    }

    fun completeSwitch() {
        snapshot.update { old ->
            val target = old.switchingTo ?: return@update old
            Snapshot(
                mode = target,
                state = if (target == RouteMode.Off) RouteState.Off else RouteState.Blocked(RouteBlock.Starting(null)),
                epoch = old.epoch + 1,
                socksPort = null,
                socksHost = RouteProxy.Loopback,
                switchingTo = null,
            )
        }
        publish()
    }

    fun reportReady(forMode: RouteMode, socksPort: Int? = null, socksHost: String = RouteProxy.Loopback) {

        if (forMode == RouteMode.Tor && (socksPort == null || socksPort !in 1..65535)) return report(forMode, RouteBlock.Failed("no socks port"))
        if (forMode == RouteMode.Proxy &&
            (socksPort == null || socksPort !in 2..65535 || !RouteProxy.isUsableProxyHost(socksHost))
        ) {
            return report(forMode, RouteBlock.Failed("no socks address"))
        }
        transition(forMode, RouteState.Ready, socksPort, if (forMode == RouteMode.Proxy) socksHost else RouteProxy.Loopback)
    }

    fun report(forMode: RouteMode, reason: RouteBlock) = transition(forMode, RouteState.Blocked(reason), null)

    private fun transition(forMode: RouteMode, next: RouteState, socksPort: Int?, socksHost: String = RouteProxy.Loopback) {
        snapshot.update { old ->
            if (forMode != old.mode || old.mode == RouteMode.Off || old.switchingTo != null) return@update old
            if (old.state == next && old.socksPort == socksPort && old.socksHost == socksHost) return@update old
            val bothStarting = old.state is RouteState.Blocked && next is RouteState.Blocked &&
                old.state.reason is RouteBlock.Starting && next.reason is RouteBlock.Starting
            Snapshot(
                mode = old.mode,
                state = next,
                epoch = if (bothStarting) old.epoch else old.epoch + 1,
                socksPort = socksPort,
                socksHost = socksHost,
                switchingTo = null,
            )
        }
        publish()
    }

    private fun publish() {
        while (true) {
            val now = snapshot.value
            publishedState.value = now.state
            publishedEpoch.value = now.epoch
            if (snapshot.value === now) return
        }
    }

    private companion object {
        val closed = RouteProxy.Socks(RouteProxy.Loopback, RouteProxy.ClosedPort)
    }
}
