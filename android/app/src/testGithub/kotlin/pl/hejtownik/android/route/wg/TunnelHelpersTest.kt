package pl.hejtownik.android.route.wg

import android.app.Application
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.wireguard.android.backend.BackendException
import com.wireguard.android.backend.Tunnel
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class TunnelHelpersTest {

    private fun config(extra: String = "", text: String = WgFixtures.text): WgConfig =
        assertIs<WgParse.Valid>(WgConfigParser.parse(text.replace("[Peer]", "$extra\n[Peer]"))).config


    @Test
    fun aDeclaredIncludedListOfOtherAppsIsReplacedByTheAppsOwnPackage() {
        val text = WgFixtures.text.replace("[Peer]", "IncludedApplications = com.other.app, com.third.app\n[Peer]")
        assertEquals(setOf("com.other.app", "com.third.app"), com.wireguard.config.Config.parse(java.io.BufferedReader(java.io.StringReader(text))).getInterface().includedApplications, "the fixture really declares them")
        val built = libraryConfigOf(text, "pl.hejtownik.app").getInterface()
        assertEquals(setOf("pl.hejtownik.app"), built.includedApplications)
        assertEquals(emptySet(), built.excludedApplications)
    }

    @Test
    fun aDeclaredExcludedListIsDroppedSoTheOwnPackageIsNeverExcluded() {
        val text = WgFixtures.text.replace("[Peer]", "ExcludedApplications = pl.hejtownik.app\n[Peer]")
        assertEquals(setOf("pl.hejtownik.app"), com.wireguard.config.Config.parse(java.io.BufferedReader(java.io.StringReader(text))).getInterface().excludedApplications, "the fixture really declares it")
        val built = libraryConfigOf(text, "pl.hejtownik.app").getInterface()
        assertEquals(setOf("pl.hejtownik.app"), built.includedApplications)
        assertEquals(emptySet(), built.excludedApplications)
    }

    @Test
    fun aConfigurationFromTheValidatorIsForcedOntoTheOwnPackageToo() {
        val built = libraryConfig(config(), "pl.hejtownik.app").getInterface()
        assertEquals(setOf("pl.hejtownik.app"), built.includedApplications)
        assertEquals(emptySet(), built.excludedApplications)
    }

    @Test
    fun theRestOfTheConfigurationReachesTheLibraryAsValidated() {
        val built = libraryConfig(config(extra = "MTU = 1380\nListenPort = 51000\n"), "pl.hejtownik.app")
        val iface = built.getInterface()
        assertEquals(WgFixtures.privateKey, iface.keyPair.privateKey.toBase64())
        assertEquals(1380, iface.mtu.get())
        assertEquals(51000, iface.listenPort.get())
        assertEquals(listOf("10.8.0.1"), iface.dnsServers.map { it.hostAddress })
        assertEquals(2, iface.addresses.size)
        assertEquals(1, built.peers.size)
        val peer = built.peers.single()
        assertEquals(WgFixtures.publicKey, peer.publicKey.toBase64())
        assertEquals(listOf(0, 0), peer.allowedIps.map { it.mask }, "both default routes")
        assertEquals("vpn.example.test", peer.endpoint.get().host)
        assertEquals(51820, peer.endpoint.get().port)
        assertTrue(peer.preSharedKey.isEmpty)
    }

    @Test
    fun theRootQueryIsSeventeenBytesWithTheIdUpFront() {
        val query = rootNsQuery(byteArrayOf(0x12, 0x34))
        assertEquals(17, query.size)
        assertEquals(listOf<Byte>(0x12, 0x34, 0x01, 0x00, 0x00, 0x01), query.take(6))
        assertEquals(listOf<Byte>(0x00, 0x00, 0x02, 0x00, 0x01), query.takeLast(5), "root name, type NS, class IN")
        assertFailsWith<IllegalArgumentException> { rootNsQuery(ByteArray(3)) }
    }



    @Test
    fun everyReasonOfTheLibraryHasAKindAndTheKnownOnesTheRightOne() {
        val expected = mapOf(
            BackendException.Reason.VPN_NOT_AUTHORIZED to TunnelFailure.NotAuthorized,
            BackendException.Reason.DNS_RESOLUTION_FAILURE to TunnelFailure.DnsFailure,
            BackendException.Reason.UNABLE_TO_START_VPN to TunnelFailure.VpnNotStarted,
            BackendException.Reason.TUN_CREATION_ERROR to TunnelFailure.TunnelNotCreated,
            BackendException.Reason.GO_ACTIVATION_ERROR_CODE to TunnelFailure.ActivationFailed,
            BackendException.Reason.TUNNEL_MISSING_CONFIG to TunnelFailure.InvalidConfig,
            BackendException.Reason.UNKNOWN_KERNEL_MODULE_NAME to TunnelFailure.Other,
            BackendException.Reason.WG_QUICK_CONFIG_ERROR_CODE to TunnelFailure.Other,
        )
        for (reason in BackendException.Reason.values()) assertEquals(expected[reason], failureOf(reason), "$reason has a mapping in this test and in the code")
    }

    @Test
    fun theTrackerFollowsTheLibrarysCallbacksAndTheAppsOwnDown() {
        val tracker = UpTracker()
        assertFalse(tracker.isUp.value)
        tracker.onStateChange(Tunnel.State.UP)
        assertTrue(tracker.isUp.value)
        tracker.onStateChange(Tunnel.State.DOWN)
        assertFalse(tracker.isUp.value, "the system destroying the service says DOWN")
        tracker.onStateChange(Tunnel.State.UP)
        tracker.onStateChange(Tunnel.State.TOGGLE)
        assertFalse(tracker.isUp.value, "only UP is up")
        tracker.onStateChange(Tunnel.State.UP)
        tracker.markDown()
        assertFalse(tracker.isUp.value)
    }

    @Test
    fun aMissingPeerOrAZeroHandshakeHasNoHandshakeTimeAndTheCountersAreKept() {
        assertEquals(TunnelStats(null, 10, 20), tunnelStatsOf(10, 20, null), "no such peer")
        assertEquals(TunnelStats(null, 10, 20), tunnelStatsOf(10, 20, 0), "never shook hands")
        assertEquals(TunnelStats(1_700_000_000_000, 10, 20), tunnelStatsOf(10, 20, 1_700_000_000_000))
    }

    @Test
    fun downBeforeUpLoadsNoNativeLibraryAndLeavesTheTunnelDown() = kotlinx.coroutines.test.runTest {
        val backend = GoTunnelBackend(org.robolectric.RuntimeEnvironment.getApplication())
        assertFalse(backend.isUp.value)
        backend.down()
        assertFalse(backend.isUp.value)
        assertEquals(null, backend.stats(config()), "a tunnel that is not up has no counters")
        backend.poke(config())
        assertTrue(backend.available)
    }
}
