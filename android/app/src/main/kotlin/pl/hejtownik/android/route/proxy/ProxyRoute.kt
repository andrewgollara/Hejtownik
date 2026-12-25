package pl.hejtownik.android.route.proxy

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import pl.hejtownik.android.route.RouteAvailability
import pl.hejtownik.android.route.RouteEngine
import pl.hejtownik.android.route.RouteFailure
import pl.hejtownik.android.route.RouteUnavailable
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteProxy
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

sealed interface ProxySetup {
    data object None : ProxySetup

    data object Invalid : ProxySetup

    data class Saved(val endpoint: ProxyEndpoint) : ProxySetup
}

sealed interface ProxyEditUi {
    data object None : ProxyEditUi

    data class Rejected(val kind: ProxyRejectKind) : ProxyEditUi

    data class Confirm(val endpoint: ProxyEndpoint) : ProxyEditUi

    data object NotSaved : ProxyEditUi
}

fun interface ProxyProbe {
    suspend fun reachable(endpoint: ProxyEndpoint): Boolean
}

class TcpProxyProbe(private val io: CoroutineDispatcher = Dispatchers.IO, private val timeoutMillis: Int = 4_000) : ProxyProbe {
    override suspend fun reachable(endpoint: ProxyEndpoint): Boolean {
        if (!RouteProxy.isIpv4Literal(endpoint.host)) return false
        val socket = Socket()
        return try {
            coroutineScope {
                val connecting = async(io) {
                    try {
                        socket.connect(InetSocketAddress(literal(endpoint.host), endpoint.port), timeoutMillis)
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                }
                try {
                    connecting.await()
                } catch (e: CancellationException) {
                    runCatching { socket.close() }
                    throw e
                }
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun literal(host: String): InetAddress {
        val parts = host.split('.').map { it.toInt() }
        return InetAddress.getByAddress(ByteArray(4) { parts[it].toByte() })
    }
}

class ProxyRoute(
    private val store: ProxyEndpointStore,
    private val scope: CoroutineScope,
    private val probe: ProxyProbe = TcpProxyProbe(),
) : RouteEngine {

    override val mode: RouteMode = RouteMode.Proxy

    private val setupState = MutableStateFlow(load())

    val setup: StateFlow<ProxySetup> get() = setupState

    override val availability: RouteAvailability
        get() = if (setupState.value is ProxySetup.Saved) RouteAvailability.Available else RouteAvailability.Unavailable(RouteUnavailable.NoProxy)

    @Volatile
    private var running: Job? = null

    private fun load(): ProxySetup = when (val stored = store.read()) {
        ProxyStored.Missing -> ProxySetup.None
        ProxyStored.Invalid -> ProxySetup.Invalid
        is ProxyStored.Saved -> ProxySetup.Saved(stored.endpoint)
    }

    fun save(endpoint: ProxyEndpoint, confirmed: Boolean): Boolean = store.write(endpoint, confirmed).also { setupState.value = load() }

    fun delete(): Boolean = store.clear().also { setupState.value = load() }

    override suspend fun start(controller: RouteController) {
        stopRunning()
        val endpoint = when (val stored = store.read()) {
            ProxyStored.Missing -> return controller.report(mode, RouteBlock.Failed(RouteFailure.NoProxy))
            ProxyStored.Invalid -> return controller.report(mode, RouteBlock.Failed(RouteFailure.InvalidProxy))
            is ProxyStored.Saved -> stored.endpoint
        }
        controller.report(mode, RouteBlock.Starting(null))

        running = scope.launch { bringUp(controller, endpoint) }
    }

    override suspend fun stop() = stopRunning()

    private suspend fun stopRunning() {
        running?.cancelAndJoin()
        running = null
    }

    private suspend fun bringUp(controller: RouteController, endpoint: ProxyEndpoint) {
        try {
            if (probe.reachable(endpoint)) {
                controller.reportReady(mode, endpoint.port, endpoint.host)
            } else {
                controller.report(mode, RouteBlock.Failed(RouteFailure.ProxyUnreachable))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

            controller.report(mode, RouteBlock.Failed(RouteFailure.StartFailed))
        }
    }
}
