package pl.hejtownik.android.ui.media

import android.app.Application
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.media.MediaPlayback
import pl.hejtownik.android.media.playbackId
import pl.hejtownik.android.settings.EmbedPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.android.route.WebViewAccess
import pl.hejtownik.android.route.WebViewGate
import pl.hejtownik.android.route.WebViewRefusal
import pl.hejtownik.android.ui.route.LocalWebViewAccess
import pl.hejtownik.android.ui.route.LocalWebViewGate
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class RecordingGate(var answer: Boolean = true) : WebViewGate {
    val published = MutableStateFlow<WebViewAccess>(WebViewAccess.Allowed(0))
    override val access: StateFlow<WebViewAccess> = published
    val asked = mutableListOf<WebViewAccess.Allowed>()
    override fun permits(allowed: WebViewAccess.Allowed): Boolean {
        asked += allowed
        return answer
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EmbedRoutedUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val url = "https://youtu.be/dQw4w9WgXcQ"
    private val id = playbackId("post", "link:$url")
    private val preview = MediaUi.LinkPreview(
        key = "link:$url", url = url, host = "youtu.be", site = null, title = null, description = null, imageUrl = null, faviconUrl = null, showPlayBadge = true,
    )
    private val card = hasContentDescription("Odtwórz film: youtu.be") and hasClickAction()
    private val opened = mutableListOf<String>()
    private lateinit var root: View
    private var access by mutableStateOf<WebViewAccess>(WebViewAccess.Allowed(0))
    private val gate = RecordingGate()

    private fun webView(): WebView? {
        fun find(v: View): WebView? = when {
            v is WebView -> v
            v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        return find(root.rootView)
    }

    private fun show() {
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(
                    LocalEmbedPolicy provides EmbedPolicy.Always,
                    LocalWebViewAccess provides access,
                    LocalWebViewGate provides gate,
                    LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } },
                ) {
                    root = androidx.compose.ui.platform.LocalView.current
                    Column { PlayableMedia(preview, id, MediaPlayback()) }
                }
            }
        }
    }

    private fun heldWith(answer: WebViewAccess, text: String) {
        access = answer
        show()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertNull(webView(), "no web view for $answer")
        compose.onNodeWithText(text, substring = true).assertIsDisplayed()
        compose.onNodeWithText("Otwórz w przeglądarce").performClick()
        assertEquals(listOf(url), opened, "the browser link stays (in Tor mode the root asks first)")
    }

    @Test
    fun withWireGuardTheGateRefusesAndThePlayerNeverMakesAWebView() =
        heldWith(WebViewAccess.Refused(WebViewRefusal.WireGuardNotVerified), "Osadzone odtwarzacze są wyłączone, dopóki ruch aplikacji idzie przez WireGuard")

    @Test
    fun withTorNotReadyThereIsNoWebViewAndTheCardSaysNothingGoesDirect() =
        heldWith(WebViewAccess.Refused(WebViewRefusal.RouteNotReady), "Osadzone odtwarzacze są wyłączone, gdy ruch idzie przez Tor")

    @Test
    fun inTorModeEvenAReadyRouteMakesNoEmbedWebViewWhileTheHoldIsOn() {
        heldWith(WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld), "Osadzone odtwarzacze są wyłączone, gdy ruch idzie przez Tor")
        assertEquals(emptyList(), gate.asked, "no WebView, so nothing to ask about")
    }

    @Test
    fun whileTheOverrideIsBeingConfirmedThereIsNoWebViewYet() = heldWith(WebViewAccess.Pending, "Sprawdzam, czy odtwarzacz może się wczytać")

    @Test
    fun aWebViewWithoutProxyOverrideRefusesEveryEmbed() =
        heldWith(WebViewAccess.Refused(WebViewRefusal.Unsupported), "Osadzone odtwarzacze są wyłączone, gdy ruch idzie przez Tor")

    @Test
    fun anOverrideThatWasNotConfirmedMeansNoWebView() =
        heldWith(WebViewAccess.Refused(WebViewRefusal.NotConfirmed), "Nie udało się skierować odtwarzacza przez Tor")

    @Test
    fun aPlayerThatWasPlayingIsTakenDownTheMomentTheGateStopsAllowingIt() {
        access = WebViewAccess.Allowed(3)
        show()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertNotNull(webView(), "the player plays while the gate allows it")
        access = WebViewAccess.Refused(WebViewRefusal.RouteNotReady)
        compose.waitForIdle()
        assertNull(webView(), "the web view is gone")

        val note = compose.onAllNodesWithText("Osadzone odtwarzacze są wyłączone, gdy ruch idzie przez Tor", substring = true).fetchSemanticsNodes().size
        val cards = compose.onAllNodes(card).fetchSemanticsNodes().size
        assertTrue(note + cards > 0, "the person is left with the note or the card, not an empty box")
    }

    @Test
    fun aNewEpochBuildsAFreshWebViewAndTheOldOneDoesNotSurvive() {
        access = WebViewAccess.Allowed(1)
        show()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        val first = assertNotNull(webView())
        access = WebViewAccess.Allowed(2)
        compose.waitForIdle()
        val second = webView()

        assertTrue(second == null || second !== first, "the web view of epoch 1 must not carry on in epoch 2")
    }

    @Test
    fun everyEmbedWebViewIsCheckedWithTheGateRightBeforeItLoads() {
        access = WebViewAccess.Allowed(5)
        show()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertNotNull(webView())
        assertTrue(gate.asked.isNotEmpty() && gate.asked.all { it == WebViewAccess.Allowed(5) }, "the host asks the gate (before the load, then through its watcher) for the answer it was made under")
    }

    @Test
    fun aWebViewTheGateNoLongerPermitsIsDestroyedUnloaded() {
        gate.answer = false
        access = WebViewAccess.Allowed(5)
        show()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertEquals(1, gate.asked.size)
        assertNull(webView(), "no WebView stays in the tree (the check throws before loadUrl)")
        compose.onNodeWithText("Nie udało się wczytać odtwarzacza.").assertIsDisplayed()
    }

    @Test
    fun aLiveWebViewIsTornDownByTheGateWatcherWithoutAnyRecomposition() {
        access = WebViewAccess.Allowed(5)
        show()
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertNotNull(webView())

        gate.answer = false
        gate.published.value = WebViewAccess.Refused(WebViewRefusal.TorWebViewsHeld)
        compose.waitForIdle()
        assertNull(webView(), "the watcher took the WebView down, not a recomposition")
    }
}
