package pl.hejtownik.android.route.wg

import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.GoBackend
import com.wireguard.android.backend.Tunnel
import com.wireguard.crypto.Key
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.SecureRandom

class GoTunnelBackend(private val app: Context) : TunnelBackend {

    override val available: Boolean = true

    private val tracker = UpTracker()
    override val isUp: StateFlow<Boolean> get() = tracker.isUp


    private val backendHolder = lazy { GoBackend(app) }
    private val backend: GoBackend get() = backendHolder.value

    private val tunnel = object : Tunnel {
        override fun getName(): String = TUNNEL_NAME


        override fun onStateChange(newState: Tunnel.State) = tracker.onStateChange(newState)
    }

    override fun consentIntent(): Intent? = VpnService.prepare(app)

    override suspend fun up(config: WgConfig) {
        val library = try {
            libraryConfig(config, app.packageName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            throw TunnelStartException(TunnelFailure.InvalidConfig)
        }
        try {

            runInterruptible(Dispatchers.IO) { backend.setState(tunnel, Tunnel.State.UP, library) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: BackendException) {
            throw TunnelStartException(failureOf(e.reason))
        } catch (_: Exception) {
            throw TunnelStartException(TunnelFailure.Other)
        }
    }

    override suspend fun down() {
        try {

            if (backendHolder.isInitialized()) runInterruptible(Dispatchers.IO) { backend.setState(tunnel, Tunnel.State.DOWN, null) }
        } finally {

            tracker.markDown()
        }
    }

    override suspend fun poke(config: WgConfig) {
        if (!isUp.value) return
        val server = config.dnsServers.firstOrNull() ?: return
        withContext(Dispatchers.IO) {
            val query = rootNsQuery(ByteArray(2).also { SecureRandom().nextBytes(it) })
            DatagramSocket().use { socket ->
                socket.send(DatagramPacket(query, query.size, InetAddress.getByName(server), DNS_PORT))
            }
        }
    }

    override suspend fun stats(config: WgConfig): TunnelStats? {
        if (!isUp.value) return null
        return withContext(Dispatchers.IO) {
            val statistics = backend.getStatistics(tunnel)
            val peer = statistics.peer(Key.fromBase64(config.peerPublicKey))
            tunnelStatsOf(statistics.totalRx(), statistics.totalTx(), peer?.latestHandshakeEpochMillis())
        }
    }

    private companion object {
        const val TUNNEL_NAME = "hejtownik"
        const val DNS_PORT = 53
    }
}
