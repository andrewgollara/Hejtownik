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
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EmbedLoadFailureUiTest {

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
    private val player = hasContentDescription("Odtwarzacz YouTube")
    private val opened = mutableListOf<String>()
    private lateinit var root: View

    private fun show(playback: MediaPlayback) {
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(
                    LocalEmbedPolicy provides EmbedPolicy.Always,
                    LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } },
                ) {
                    root = androidx.compose.ui.platform.LocalView.current
                    Column { PlayableMedia(preview, id, playback) }
                }
            }
        }
        compose.onNode(card).performClick()
        compose.waitForIdle()
    }

    private fun webView(): WebView? {
        fun find(v: View): WebView? = when {
            v is WebView -> v
            v is ViewGroup -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        return find(root.rootView)
    }

    @Test
    fun aPageThatNeverFinishesLoadingEndsInThePanelWithRetryAndTheBrowser() {
        val playback = MediaPlayback()
        show(playback)
        compose.onNode(player).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS - 1_000)
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()

        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onNodeWithText("Nie udało się wczytać odtwarzacza.").assertIsDisplayed()
        compose.onNodeWithText("Spróbuj ponownie").assertIsDisplayed()
        compose.onNodeWithText("Otwórz w przeglądarce").assertIsDisplayed()
        compose.onAllNodes(player).assertCountEquals(0)
    }

    @Test
    fun theBrowserButtonOfThePanelOpensTheLinkAsThePostHadIt() {
        show(MediaPlayback())
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS + 1_000)
        compose.waitForIdle()
        compose.onNodeWithText("Otwórz w przeglądarce").performClick()
        assertEquals(listOf(url), opened)
    }

    @Test
    fun tryAgainBuildsANewPlayerWithAFreshTimer() {
        show(MediaPlayback())
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS + 1_000)
        compose.waitForIdle()
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS - 1_000)
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        compose.onNodeWithText("Nie udało się wczytać odtwarzacza.").assertIsDisplayed()
    }

    @Test
    fun aPageThatDidFinishLoadingIsLeftAlone() {
        val playback = MediaPlayback()
        show(playback)
        val view = assertNotNull(webView(), "the player is a web view")
        compose.runOnIdle { view.webViewClient.onPageFinished(view, "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ") }
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS * 3)
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()
        compose.onAllNodesWithText("Nie udało się wczytać odtwarzacza.").assertCountEquals(0)
    }

    @Test
    fun aPageThatOnlyStartedLoadingStillTimesOut() {
        show(MediaPlayback())
        val view = assertNotNull(webView())
        compose.runOnIdle { view.webViewClient.onPageStarted(view, "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ", null) }
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS + 1_000)
        compose.waitForIdle()
        compose.onNodeWithText("Nie udało się wczytać odtwarzacza.").assertIsDisplayed()
    }

    @Test
    fun aPlayerThatLeftTheCompositionMakesNoPanelAndOpensNothing() {
        val playback = MediaPlayback()
        var visible by mutableStateOf(true)
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(
                    LocalEmbedPolicy provides EmbedPolicy.Always,
                    LocalUriHandler provides object : UriHandler { override fun openUri(uri: String) { opened += uri } },
                ) {
                    Column { if (visible) PlayableMedia(preview, id, playback) }
                }
            }
        }
        compose.onNode(card).performClick()
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()
        compose.runOnIdle { visible = false }
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS + 5_000)
        compose.waitForIdle()
        compose.onAllNodesWithText("Nie udało się wczytać odtwarzacza.").assertCountEquals(0)
        compose.onAllNodes(player).assertCountEquals(0)
        assertEquals(emptyList(), opened)
    }

    @Test
    fun aPageThatLoadedAndFailedLaterGetsAFreshTimerAfterTryAgain() {
        show(MediaPlayback())
        val first = assertNotNull(webView())
        compose.runOnIdle { first.webViewClient.onPageFinished(first, "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ") }

        val gone = object : RenderProcessGoneDetail() {
            override fun didCrash() = true
            override fun rendererPriorityAtExit() = 0
        }
        compose.runOnIdle { first.webViewClient.onRenderProcessGone(first, gone) }
        compose.waitForIdle()
        compose.onNodeWithText("Nie udało się wczytać odtwarzacza.").assertIsDisplayed()

        compose.onNodeWithText("Spróbuj ponownie").performClick()
        compose.waitForIdle()
        compose.onNode(player).assertIsDisplayed()

        compose.mainClock.advanceTimeBy(EMBED_LOAD_TIMEOUT_MS + 1_000)
        compose.waitForIdle()
        compose.onNodeWithText("Nie udało się wczytać odtwarzacza.").assertIsDisplayed()
    }
}
