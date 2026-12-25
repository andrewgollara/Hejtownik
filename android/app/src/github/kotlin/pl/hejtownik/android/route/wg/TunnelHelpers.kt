package pl.hejtownik.android.route.wg

import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.Tunnel
import com.wireguard.config.Config
import com.wireguard.config.Interface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedReader
import java.io.StringReader

internal fun libraryConfig(config: WgConfig, packageName: String): Config = libraryConfigOf(config.canonicalText(), packageName)

internal fun libraryConfigOf(text: String, packageName: String): Config {
    val parsed = Config.parse(BufferedReader(StringReader(text)))
    val declared = parsed.getInterface()
    val forced = Interface.Builder()
        .addAddresses(declared.addresses)
        .addDnsServers(declared.dnsServers)
        .addDnsSearchDomains(declared.dnsSearchDomains)
        .setKeyPair(declared.keyPair)
        .includeApplication(packageName)
    if (declared.listenPort.isPresent) forced.setListenPort(declared.listenPort.get())
    if (declared.mtu.isPresent) forced.setMtu(declared.mtu.get())
    return Config.Builder().setInterface(forced.build()).addPeers(parsed.peers).build()
}

internal fun rootNsQuery(id: ByteArray): ByteArray {
    require(id.size == 2) { "a DNS id is two bytes" }
    return id + byteArrayOf(0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0, 0x00, 0x00, 0x02, 0x00, 0x01)
}

internal fun failureOf(reason: BackendException.Reason): TunnelFailure = when (reason) {
    BackendException.Reason.VPN_NOT_AUTHORIZED -> TunnelFailure.NotAuthorized
    BackendException.Reason.DNS_RESOLUTION_FAILURE -> TunnelFailure.DnsFailure
    BackendException.Reason.UNABLE_TO_START_VPN -> TunnelFailure.VpnNotStarted
    BackendException.Reason.TUN_CREATION_ERROR -> TunnelFailure.TunnelNotCreated
    BackendException.Reason.GO_ACTIVATION_ERROR_CODE -> TunnelFailure.ActivationFailed
    BackendException.Reason.TUNNEL_MISSING_CONFIG -> TunnelFailure.InvalidConfig
    else -> TunnelFailure.Other
}

internal fun tunnelStatsOf(totalRx: Long, totalTx: Long, peerLatestHandshakeEpochMillis: Long?): TunnelStats =
    TunnelStats(lastHandshakeEpochMillis = peerLatestHandshakeEpochMillis?.takeIf { it > 0 }, rxBytes = totalRx, txBytes = totalTx)

internal class UpTracker {
    private val state = MutableStateFlow(false)
    val isUp: StateFlow<Boolean> get() = state

    fun onStateChange(newState: Tunnel.State) {
        state.value = newState == Tunnel.State.UP
    }

    fun markDown() {
        state.value = false
    }
}
