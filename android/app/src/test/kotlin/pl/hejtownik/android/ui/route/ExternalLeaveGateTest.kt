package pl.hejtownik.android.ui.route

import android.content.ActivityNotFoundException
import androidx.compose.ui.platform.UriHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExternalLeaveGateTest {

    private var asking = true
    private val gate = ExternalLeaveGate(mustAsk = { asking })
    private val fired = mutableListOf<String>()

    @Test
    fun withTorOnNothingFiresUntilThePersonConfirms() {
        gate.request(LeaveKind.Browser) { fired += "open" }
        assertEquals(LeaveKind.Browser, gate.pending?.kind)
        assertEquals(emptyList(), fired)
        gate.confirm()
        assertEquals(listOf("open"), fired)
        assertNull(gate.pending)
        gate.confirm()
        assertEquals(listOf("open"), fired, "a second confirm fires nothing")
    }

    @Test
    fun theQuestionKnowsWhichRouteTheLinkLeaves() {

        var mode = pl.hejtownik.core.route.RouteMode.Tor
        val named = ExternalLeaveGate(mustAsk = { true }, modeNow = { mode })
        named.request(LeaveKind.Browser) { }
        assertEquals(pl.hejtownik.core.route.RouteMode.Tor, named.pending?.mode)
        mode = pl.hejtownik.core.route.RouteMode.Proxy
        named.request(LeaveKind.Share) { }
        assertEquals(pl.hejtownik.core.route.RouteMode.Proxy, named.pending?.mode)
    }

    @Test
    fun cancelFiresNothingEver() {
        gate.request(LeaveKind.Share) { fired += "share" }
        gate.dismiss()
        gate.confirm()
        assertEquals(emptyList(), fired)
        assertNull(gate.pending)
    }

    @Test
    fun withTorOffTheActionRunsAtOnceAndNoQuestionIsAsked() {
        asking = false
        gate.request(LeaveKind.Browser) { fired += "open" }
        assertEquals(listOf("open"), fired)
        assertNull(gate.pending)
    }

    @Test
    fun aSecondRequestReplacesTheFirstSoOnlyTheLatestCanFire() {
        gate.request(LeaveKind.Browser) { fired += "first" }
        gate.request(LeaveKind.Share) { fired += "second" }
        assertEquals(LeaveKind.Share, gate.pending?.kind)
        gate.confirm()
        assertEquals(listOf("second"), fired)
    }

    @Test
    fun theModeIsReadAtTheTapNotAtTheStart() {
        asking = false
        gate.request(LeaveKind.Browser) { fired += "a" }
        asking = true
        gate.request(LeaveKind.Browser) { fired += "b" }
        assertEquals(listOf("a"), fired)
        assertEquals(LeaveKind.Browser, gate.pending?.kind)
    }

    @Test
    fun theUriHandlerHandsOverOnlyAfterConfirmationAndSurvivesADeviceWithNoBrowser() {
        val opened = mutableListOf<String>()
        val delegate = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        val handler = LeavingUriHandler(delegate, gate)
        handler.openUri("https://example.org/a")
        assertEquals(emptyList(), opened)
        gate.confirm()
        assertEquals(listOf("https://example.org/a"), opened)

        val none = LeavingUriHandler(object : UriHandler { override fun openUri(uri: String) = throw ActivityNotFoundException("none") }, gate)
        none.openUri("https://example.org/b")
        gate.confirm()
        assertNull(gate.pending)
    }
}
