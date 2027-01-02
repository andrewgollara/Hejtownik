package pl.hejtownik.android.route.wg

import pl.hejtownik.core.route.RouteBlock

object WgFailure {
    const val HANDSHAKE_SECONDS: Int = 20

    const val NothingSent: String = "wg_nothing_sent"

    const val VpnNotStarted: String = "wg_vpn_not_started"

    const val TunnelRefused: String = "wg_tunnel_refused"

    private const val INVALID_PREFIX = "wg_invalid_"

    fun invalidField(kind: WgRejectKind): String? = if (optionOf(kind) == null) null else INVALID_PREFIX + kind.name

    fun fieldOf(reason: RouteBlock): WgRejectKind? = WgRejectKind.entries.firstOrNull { kind -> invalidField(kind)?.let { reason == RouteBlock.Failed(it) } == true }

    internal class Field(val option: String, val missing: Boolean)

    internal fun optionOf(kind: WgRejectKind): Field? = when (kind) {
        WgRejectKind.MissingPrivateKey -> Field("PrivateKey", true)
        WgRejectKind.BadPrivateKey -> Field("PrivateKey", false)
        WgRejectKind.MissingAddress -> Field("Address", true)
        WgRejectKind.BadAddress -> Field("Address", false)
        WgRejectKind.MissingDns -> Field("DNS", true)
        WgRejectKind.BadDns -> Field("DNS", false)
        WgRejectKind.BadMtu -> Field("MTU", false)
        WgRejectKind.BadListenPort -> Field("ListenPort", false)
        WgRejectKind.MissingPublicKey -> Field("PublicKey", true)
        WgRejectKind.BadPublicKey -> Field("PublicKey", false)
        WgRejectKind.BadPresharedKey -> Field("PresharedKey", false)
        WgRejectKind.MissingEndpoint -> Field("Endpoint", true)
        WgRejectKind.BadEndpoint -> Field("Endpoint", false)
        WgRejectKind.MissingAllowedIps -> Field("AllowedIPs", true)
        WgRejectKind.BadAllowedIps, WgRejectKind.NotFullTunnelV4, WgRejectKind.NotFullTunnelV6 -> Field("AllowedIPs", false)
        WgRejectKind.BadKeepalive -> Field("PersistentKeepalive", false)
        WgRejectKind.Empty, WgRejectKind.TooLong, WgRejectKind.Syntax, WgRejectKind.UnknownSection, WgRejectKind.UnknownOption, WgRejectKind.Script,
        WgRejectKind.DuplicateOption, WgRejectKind.NoInterface, WgRejectKind.ManyInterfaces, WgRejectKind.NoPeer, WgRejectKind.ManyPeers,
        -> null
    }
}
