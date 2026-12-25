package pl.hejtownik.android.login

import android.app.Application
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.route.WebViewAccess
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.android.route.WebViewRefusal
import pl.hejtownik.core.auth.WebSignInOutcome
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AndroidWebLoginDriverGateTest {

    private class FakeGate(initial: WebViewAccess, var permit: Boolean = true) : WebViewGate {
        val published = MutableStateFlow(initial)
        override val access: StateFlow<WebViewAccess> = published
        override fun permits(allowed: WebViewAccess.Allowed): Boolean = permit
    }

    private var contextAsked = 0
    private val url = "https://www.hejto.pl/logowanie"

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val appContext: Application get() = ApplicationProvider.getApplicationContext()

    private fun liveDriver(gate: WebViewGate) = AndroidWebLoginDriver(contextProvider = { appContext }, gate = gate)

    private fun AndroidWebLoginDriver.view(): WebView? = AndroidWebLoginDriver::class.java.getDeclaredField("webView").apply { isAccessible = true }.get(this) as WebView?

    private fun driver(gate: WebViewGate) = AndroidWebLoginDriver(contextProvider = { contextAsked++; error("no WebView may be made") }, gate = gate)

    @Test
    fun everyRefusalIsTheNoFormOutcomeAndNoWebViewIsMade() = runTest {
        for (why in WebViewRefusal.entries) {
            val outcome = driver(FakeGate(WebViewAccess.Refused(why))).signIn(url, "u", "p")
            assertEquals(WebSignInOutcome.FormNotFound, outcome, "$why")
        }
        assertEquals(0, contextAsked)
    }

    @Test
    fun anAnswerThatTheRouteHasAlreadyOutrunIsRefusedToo() = runTest {
        val outcome = driver(FakeGate(WebViewAccess.Allowed(4), permit = false)).signIn(url, "u", "p")
        assertEquals(WebSignInOutcome.FormNotFound, outcome, "Allowed(4) was published, but the route has moved on (a switch to Tor): no plain WebView")
        assertEquals(0, contextAsked)
    }

    @Test
    fun aNavigationAwayFromTheSiteNeverReachesTheGateOrTheContext() = runTest {
        val outcome = driver(FakeGate(WebViewAccess.Allowed(1))).signIn("https://example.org/logowanie", "u", "p")
        assertEquals(WebSignInOutcome.FormNotFound, outcome)
        assertEquals(0, contextAsked)
    }



    private fun TestScope.startSignIn(driver: AndroidWebLoginDriver): Deferred<WebSignInOutcome> {
        val outcome = async { driver.signIn(url, "user", "pa55word") }
        runCurrent()
        return outcome
    }

    private fun lastScript(view: WebView) = shadowOf(view).lastEvaluatedJavascript.orEmpty()

    private fun answer(view: WebView, value: String) = shadowOf(view).lastEvaluatedJavascriptCallback.onReceiveValue("\"$value\"")

    @Test
    fun revocationWhileTheFormIsBeingLookedForDestroysTheViewAndNeverSubmits() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        val driver = liveDriver(gate)
        val outcome = startSignIn(driver)
        val view = assertNotNull(driver.view(), "the sign-in made its view and is waiting for the probe")
        gate.permit = false
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld)
        runCurrent()
        assertEquals(WebSignInOutcome.FormNotFound, outcome.await())
        assertNull(driver.view(), "destroyed")
        assertFalse("pa55word" in lastScript(view), "the credentials were never typed")
    }

    @Test
    fun revocationWhileTheSubmitWaitsForThePageCancelsItAndDestroysTheView() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        val driver = liveDriver(gate)
        val outcome = startSignIn(driver)
        val view = assertNotNull(driver.view())
        answer(view, "form")
        runCurrent()
        assertTrue("pa55word" in lastScript(view), "the submit is in flight")
        gate.permit = false
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.WireGuardNotVerified)
        runCurrent()
        assertEquals(WebSignInOutcome.FormNotFound, outcome.await(), "the pending evaluation is cancelled, its late answer changes nothing")
        assertNull(driver.view())
        assertEquals(emptyMap(), driver.cookies("https://www.hejto.pl") { true }, "nothing of this sign-in is read afterwards")
    }

    @Test
    fun aRouteRevokedAfterSignInReturnedStillDestroysTheViewAndCookiesComeBackEmpty() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        val driver = liveDriver(gate)
        val outcome = startSignIn(driver)
        val view = assertNotNull(driver.view())
        answer(view, "form")
        runCurrent()
        answer(view, "submitted")
        runCurrent()
        advanceTimeBy(600)
        runCurrent()
        answer(view, "rejected")
        runCurrent()
        assertEquals(WebSignInOutcome.CredentialsRejected, outcome.await(), "the sign-in is over; the view lives on until clear()")
        assertNotNull(driver.view())

        gate.permit = false
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld)
        runCurrent()
        assertNull(driver.view())
        assertEquals(emptyMap(), driver.cookies("https://www.hejto.pl") { true })
    }

    @Test
    fun cookiesAreNotReadFromAViewTheGateNoLongerPermitsEvenBeforeTheWatcherHeardIt() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        val driver = liveDriver(gate)
        val outcome = startSignIn(driver)
        val view = assertNotNull(driver.view())
        answer(view, "form")
        runCurrent()
        answer(view, "submitted")
        runCurrent()
        advanceTimeBy(600)
        runCurrent()
        answer(view, "rejected")
        runCurrent()
        outcome.await()
        gate.permit = false
        assertEquals(emptyMap(), driver.cookies("https://www.hejto.pl") { true })
        assertNull(driver.view(), "the check in cookies() destroyed it")
    }

    @Test
    fun aRouteThatMovedDuringTheWaitIsCaughtBeforeTheCookiesAreRead() = runTest {
        val gate = FakeGate(WebViewAccess.Allowed(1))
        val driver = liveDriver(gate)
        val outcome = startSignIn(driver)
        val view = assertNotNull(driver.view())
        answer(view, "form")
        runCurrent()
        answer(view, "submitted")
        runCurrent()

        gate.permit = false
        advanceTimeBy(600)
        runCurrent()
        assertEquals(WebSignInOutcome.FormNotFound, outcome.await())
        assertNull(driver.view())
    }
}
