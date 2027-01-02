package pl.hejtownik.android.route

import pl.hejtownik.android.R
import pl.hejtownik.android.route.proxy.ProxyRejectKind
import pl.hejtownik.android.route.wg.WgFailure
import pl.hejtownik.android.route.wg.WgRejectKind
import pl.hejtownik.core.route.RouteBlock
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RouteTextsTest {

    @Test
    fun everyReasonHasALineOfItsOwn() {
        val all = listOf(
            RouteBlock.ModuleMissing, RouteBlock.ModuleInvalid, RouteBlock.Starting(null), RouteBlock.Starting(45), RouteBlock.Failed("x"),
            RouteBlock.Failed(RouteFailure.NotAvailable), RouteBlock.Failed(RouteFailure.NoConfig), RouteBlock.Failed(RouteFailure.InvalidConfig),
            RouteBlock.Failed(RouteFailure.HandshakeTimeout), RouteBlock.Failed(RouteFailure.ServerNotFound),
            RouteBlock.Failed(WgFailure.NothingSent), RouteBlock.Failed(WgFailure.VpnNotStarted), RouteBlock.Failed(WgFailure.TunnelRefused),
            RouteBlock.Failed(WgFailure.invalidField(WgRejectKind.BadEndpoint)!!), RouteBlock.Failed(WgFailure.invalidField(WgRejectKind.MissingPublicKey)!!),
            RouteBlock.Failed(RouteFailure.TorTimeout), RouteBlock.Failed(RouteFailure.TorStartRefused),
            RouteBlock.Failed(RouteFailure.NoProxy), RouteBlock.Failed(RouteFailure.InvalidProxy), RouteBlock.Failed(RouteFailure.ProxyUnreachable), RouteBlock.TunnelDown, RouteBlock.ConsentNeeded, RouteBlock.Switching, RouteBlock.WebViewUnsupported,
        )
        val lines = all.map { reasonLine(RouteMode.Tor, it) }
        assertEquals(lines.size, lines.toSet().size, "two reasons share one line: $lines")
    }

    @Test
    fun startingNamesTheModeAndTheProgressOnlyWhenKnown() {
        assertEquals(RouteLine(R.string.route_reason_starting, listOf(RouteMode.Tor)), reasonLine(RouteMode.Tor, RouteBlock.Starting(null)))
        assertEquals(RouteLine(R.string.route_reason_starting_percent, listOf(RouteMode.Tor, 45)), reasonLine(RouteMode.Tor, RouteBlock.Starting(45)))
    }

    @Test
    fun anEngineThatIsNotThereYetIsSaidSoAndOtherFailuresAreNotDressedUpAsThat() {
        assertEquals(RouteLine(R.string.route_reason_not_available, listOf(RouteMode.WireGuard)), reasonLine(RouteMode.WireGuard, RouteBlock.Failed(RouteFailure.NotAvailable)))
        assertEquals(RouteLine(R.string.route_reason_failed, listOf(RouteMode.Tor)), reasonLine(RouteMode.Tor, RouteBlock.Failed("whatever the engine said")))
    }

    @Test
    fun theTorFailuresSayWhatHappenedWithoutShowingACode() {
        assertEquals(RouteLine(R.string.route_reason_tor_timeout), reasonLine(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorTimeout)))
        assertEquals(RouteLine(R.string.route_reason_tor_start_refused), reasonLine(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStartRefused)))

        assertEquals(RouteLine(R.string.route_reason_failed, listOf(RouteMode.Tor)), reasonLine(RouteMode.Tor, RouteBlock.Failed(RouteFailure.TorStopped)))
    }

    @Test
    fun theProxyFailuresSayWhatHappenedAndTheReadyLineClaimsNoMoreThanAnAnsweringAddress() {
        assertEquals(RouteLine(R.string.route_reason_no_proxy), reasonLine(RouteMode.Proxy, RouteBlock.Failed(RouteFailure.NoProxy)))
        assertEquals(RouteLine(R.string.route_reason_invalid_proxy), reasonLine(RouteMode.Proxy, RouteBlock.Failed(RouteFailure.InvalidProxy)))
        assertEquals(RouteLine(R.string.route_reason_proxy_unreachable), reasonLine(RouteMode.Proxy, RouteBlock.Failed(RouteFailure.ProxyUnreachable)))
        assertEquals(RouteLine(R.string.route_status_proxy_ready), statusLine(RouteView(RouteMode.Proxy, RouteState.Ready)))
        assertEquals(R.string.route_mode_proxy, routeModeNameRes(RouteMode.Proxy))
    }

    @Test
    fun everyProxyRefusalHasItsOwnLine() {
        val lines = ProxyRejectKind.entries.map { proxyRejectRes(it) }
        assertEquals(lines.size, lines.toSet().size, "two refusals share one line")
    }

    @Test
    fun theStatusOfAnOpenGateAndOfAClosedOne() {
        assertEquals(RouteLine(R.string.route_status_off), statusLine(RouteView(RouteMode.Off, RouteState.Off)))
        assertEquals(RouteLine(R.string.route_status_ready, listOf(RouteMode.Tor)), statusLine(RouteView(RouteMode.Tor, RouteState.Ready)))
        assertEquals(reasonLine(RouteMode.Tor, RouteBlock.TunnelDown), statusLine(RouteView(RouteMode.Tor, RouteState.Blocked(RouteBlock.TunnelDown))))
    }

    @Test
    fun onlyAClosedGateHasABanner() {
        assertEquals(null, bannerLine(RouteView(RouteMode.Off, RouteState.Off)))
        assertEquals(null, bannerLine(RouteView(RouteMode.Tor, RouteState.Ready)))
        assertNotEquals(null, bannerLine(RouteView(RouteMode.Tor, RouteState.Blocked(RouteBlock.Switching))))
    }

    @Test
    fun theModeNamesAreTheRealNames() {
        assertTrue(routeModeNameRes(RouteMode.Tor) == R.string.route_mode_tor)
        assertTrue(routeModeNameRes(RouteMode.WireGuard) == R.string.route_mode_wireguard)
        assertTrue(routeModeNameRes(RouteMode.Off) == R.string.route_mode_off)
    }



    @Test
    fun aGenericStartFailureStaysTheGenericLineAndTheWireGuardCodesHaveTheirOwn() {
        assertEquals(RouteLine(R.string.route_reason_failed, listOf(RouteMode.WireGuard)), reasonLine(RouteMode.WireGuard, RouteBlock.Failed(RouteFailure.StartFailed)))
        assertEquals(RouteLine(R.string.route_reason_no_config), reasonLine(RouteMode.WireGuard, RouteBlock.Failed(RouteFailure.NoConfig)))
        assertEquals(RouteLine(R.string.route_wg_diag_timeout, listOf(WgFailure.HANDSHAKE_SECONDS)), reasonLine(RouteMode.WireGuard, RouteBlock.Failed(RouteFailure.HandshakeTimeout)))
    }



    @Test
    fun theReasonsForNoWireGuardConnectionHaveWordsOfTheirOwn() {
        fun line(reason: RouteBlock) = reasonLine(RouteMode.WireGuard, reason)
        assertEquals(RouteLine(R.string.route_reason_consent), line(RouteBlock.ConsentNeeded))
        assertEquals(RouteLine(R.string.route_wg_diag_server_not_found), line(RouteBlock.Failed(RouteFailure.ServerNotFound)))
        assertEquals(RouteLine(R.string.route_wg_diag_nothing_sent), line(RouteBlock.Failed(WgFailure.NothingSent)))
        assertEquals(RouteLine(R.string.route_wg_diag_vpn_not_started), line(RouteBlock.Failed(WgFailure.VpnNotStarted)))
        assertEquals(RouteLine(R.string.route_wg_diag_tunnel_refused), line(RouteBlock.Failed(WgFailure.TunnelRefused)))
        assertEquals(RouteLine(R.string.route_reason_invalid_config), line(RouteBlock.Failed(RouteFailure.InvalidConfig)))
    }

    @Test
    fun aRuleOfTheStoredConfigurationIsNamedByItsFieldOnly() {
        fun line(kind: WgRejectKind) = reasonLine(RouteMode.WireGuard, RouteBlock.Failed(WgFailure.invalidField(kind)!!))
        assertEquals(RouteLine(R.string.route_wg_diag_invalid_field, listOf("Endpoint")), line(WgRejectKind.BadEndpoint))
        assertEquals(RouteLine(R.string.route_wg_diag_invalid_field, listOf("AllowedIPs")), line(WgRejectKind.NotFullTunnelV6))
        assertEquals(RouteLine(R.string.route_wg_diag_missing_field, listOf("PublicKey")), line(WgRejectKind.MissingPublicKey))
        assertEquals(RouteLine(R.string.route_wg_diag_missing_field, listOf("DNS")), line(WgRejectKind.MissingDns))

        for (kind in listOf(WgRejectKind.Empty, WgRejectKind.TooLong, WgRejectKind.Syntax, WgRejectKind.Script, WgRejectKind.ManyPeers, WgRejectKind.NoInterface)) {
            assertEquals(null, WgFailure.invalidField(kind), kind.name)
        }
    }

    @Test
    fun everyFieldRuleNamesARealOptionOfTheFile() {
        val options = setOf("PrivateKey", "Address", "DNS", "MTU", "ListenPort", "PublicKey", "PresharedKey", "Endpoint", "AllowedIPs", "PersistentKeepalive")
        for (kind in WgRejectKind.entries) {
            val code = WgFailure.invalidField(kind) ?: continue
            val shown = reasonLine(RouteMode.WireGuard, RouteBlock.Failed(code)).args.single()
            assertTrue(shown in options, "$kind -> $shown")
        }
    }

    @Test
    fun theCheckTellsNothingSentFromSentButSilent() {
        val nothing = checkLines(RouteCheck.Handshake(null, 0, 0))
        assertEquals(listOf(R.string.route_check_no_handshake, R.string.route_wg_diag_check_nothing_sent, R.string.route_check_traffic, R.string.route_check_no_request), nothing.map { it.res })
        val silent = checkLines(RouteCheck.Handshake(null, 0, 148))
        assertEquals(listOf(R.string.route_check_no_handshake, R.string.route_wg_diag_check_silent, R.string.route_check_traffic, R.string.route_check_no_request), silent.map { it.res })

        assertEquals(3, checkLines(RouteCheck.Handshake(5, 1, 1)).size)
    }

    @Test
    fun everyRuleOfTheValidatorHasASentenceOfItsOwn() {
        val all = WgRejectKind.entries.map { rejectRes(it) }
        assertEquals(WgRejectKind.entries.size, all.toSet().size, "two rules share one sentence")
    }

    @Test
    fun bytesAreShownForPeopleWithADecimalComma() {
        assertEquals("0 B", formatBytes(0))
        assertEquals("1023 B", formatBytes(1023))
        assertEquals("1,0 KB", formatBytes(1024))
        assertEquals("12,1 KB", formatBytes(12_345))
        assertEquals("1,5 MB", formatBytes(1_572_864))
        assertEquals("2,0 GB", formatBytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun theCheckSaysWhatTheEngineKnowsAndAlwaysThatNothingWasSent() {
        assertEquals(listOf(RouteLine(R.string.route_check_unavailable)), checkLines(RouteCheck.NotAvailable))
        assertEquals(listOf(RouteLine(R.string.route_check_tunnel_down), RouteLine(R.string.route_check_no_request)), checkLines(RouteCheck.TunnelNotUp))
        val none = checkLines(RouteCheck.Handshake(null, 0, 0))
        assertEquals(RouteLine(R.string.route_check_no_handshake), none.first())
        assertEquals(RouteLine(R.string.route_check_no_request), none.last())
        assertEquals(RouteLine(R.string.route_check_handshake_seconds, listOf(5)), checkLines(RouteCheck.Handshake(5, 1, 1)).first())
        assertEquals(RouteLine(R.string.route_check_handshake_minutes, listOf(7)), checkLines(RouteCheck.Handshake(7 * 60 + 3, 1, 1)).first())
        assertEquals(RouteLine(R.string.route_check_handshake_hours, listOf(3)), checkLines(RouteCheck.Handshake(3 * 3600 + 9, 1, 1)).first())
        assertEquals(RouteLine(R.string.route_check_traffic, listOf("1,0 KB", "12 B")), checkLines(RouteCheck.Handshake(1, 1024, 12))[1])
    }
}
