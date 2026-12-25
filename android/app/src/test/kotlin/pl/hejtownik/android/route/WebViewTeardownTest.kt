package pl.hejtownik.android.route

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WebViewTeardownTest {

    private class FakeGate(initial: WebViewAccess, var permit: Boolean = true) : WebViewGate {
        val published = MutableStateFlow(initial)
        override val access: StateFlow<WebViewAccess> = published
        override fun permits(allowed: WebViewAccess.Allowed): Boolean = permit
    }

    @Test
    fun theWebViewGoesTheMomentTheAnswerChangesAndOnlyOnce() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        var revoked = 0
        gate.watch(WebViewAccess.Allowed(1), backgroundScope) { revoked++ }
        runCurrent()
        assertEquals(0, revoked, "still permitted: the WebView lives")
        gate.permit = false
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld)
        runCurrent()
        assertEquals(1, revoked)
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.RouteNotReady)
        runCurrent()
        assertEquals(1, revoked, "taken down once, not again")
    }

    @Test
    fun aWebViewMadeAgainstAnAlreadyStaleAnswerIsDroppedAtOnce() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1), permit = false)
        var revoked = false
        gate.watch(WebViewAccess.Allowed(1), backgroundScope) { revoked = true }
        runCurrent()
        assertTrue(revoked)
    }

    @Test
    fun cancellingTheWatcherLeavesTheWebViewToItsHost() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        var revoked = false
        val job = gate.watch(WebViewAccess.Allowed(1), backgroundScope) { revoked = true }
        runCurrent()
        job.cancel()
        gate.permit = false
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld)
        runCurrent()
        assertEquals(false, revoked)
    }
}
