package pl.hejtownik.android.ui.media

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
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
import pl.hejtownik.android.media.commentEmbedsOf
import pl.hejtownik.android.media.playbackId
import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class EmbedPlayFlowUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val url = "https://youtu.be/dQw4w9WgXcQ"
    private val postId = playbackId("post", "link:$url")

    private val preview = MediaUi.LinkPreview(
        key = "link:$url", url = url, host = "youtu.be", site = "YouTube", title = null, description = null,
        imageUrl = null, faviconUrl = null, showPlayBadge = true,
    )

    private val card = hasContentDescription("Odtwórz film: youtu.be") and hasClickAction()
    private val player = hasContentDescription("Odtwarzacz YouTube")

    private fun showPost(policy: EmbedPolicy, playback: MediaPlayback, opened: MutableList<String> = mutableListOf()) {
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(LocalEmbedPolicy provides policy, LocalUriHandler provides recordingHandler(opened)) {
                    Column { PlayableMedia(preview, postId, playback) }
                }
            }
        }
    }

    private fun showComment(policy: EmbedPolicy, playback: MediaPlayback, opened: MutableList<String> = mutableListOf()) {
        val comment = CommentUi(
            id = "c1", authorName = "kasia", authorAvatarUrl = null, timeLabel = "1 min", contentMarkdown = url,
            likeCount = 0, liked = false, depth = 0, media = commentEmbedsOf(url),
        )
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(LocalEmbedPolicy provides policy, LocalUriHandler provides recordingHandler(opened)) {
                    Column {
                        for (row in flattenComments(listOf(comment), emptySet())) {
                            HejtoCommentItem(
                                row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {},
                                mediaContent = { media, number -> PlayableMedia(media, playbackId("post", "comment:c1|${media.key}"), playback, number = number) },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun recordingHandler(opened: MutableList<String>) = object : UriHandler {
        override fun openUri(uri: String) { opened += uri }
    }

    private fun assertPlayerShown(playback: MediaPlayback, id: String) {
        compose.onAllNodesWithText("Odtwórz").assertCountEquals(0)
        compose.onAllNodes(card).assertCountEquals(0)
        compose.onNode(player).assertIsDisplayed()
        assertTrue(playback.isActive(id), "the playback is still active")
    }

    private fun settle() {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(3_000)
        compose.waitForIdle()
    }

    @Test
    fun postUnderAskPlayAfterTheTapShowsThePlayerAndKeepsPlaying() {
        val playback = MediaPlayback()
        showPost(EmbedPolicy.Ask, playback)
        compose.onNode(card).performClick()
        compose.onNodeWithText("Odtwórz").assertIsDisplayed()
        compose.onNode(player).assertDoesNotExist()
        settle()
        compose.onNode(player).assertDoesNotExist()
        compose.onNodeWithText("Odtwórz").performClick()
        compose.waitForIdle()
        assertPlayerShown(playback, postId)
        settle()
        assertPlayerShown(playback, postId)
    }

    @Test
    fun postUnderAlwaysTheTapGoesStraightToThePlayerAndKeepsPlaying() {
        val playback = MediaPlayback()
        showPost(EmbedPolicy.Always, playback)
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertPlayerShown(playback, postId)
        settle()
        assertPlayerShown(playback, postId)
    }

    @Test
    fun commentUnderAskPlayAfterTheTapShowsThePlayerAndKeepsPlaying() {
        val playback = MediaPlayback()
        showComment(EmbedPolicy.Ask, playback)
        val id = playbackId("post", "comment:c1|link:$url")
        compose.onNode(card).performClick()
        compose.onNodeWithText("Odtwórz").performClick()
        compose.waitForIdle()
        assertPlayerShown(playback, id)
        settle()
        assertPlayerShown(playback, id)
    }

    @Test
    fun commentUnderAlwaysTheTapGoesStraightToThePlayerAndKeepsPlaying() {
        val playback = MediaPlayback()
        showComment(EmbedPolicy.Always, playback)
        val id = playbackId("post", "comment:c1|link:$url")
        compose.onNode(card).performClick()
        compose.waitForIdle()
        assertPlayerShown(playback, id)
        settle()
        assertPlayerShown(playback, id)
    }

    @Test
    fun theAskPlaceholderItselfSurvivesTheGraceWhileItIsOnScreen() {
        val playback = MediaPlayback()
        showPost(EmbedPolicy.Ask, playback)
        compose.onNode(card).performClick()
        settle()
        compose.onNodeWithText("Odtwórz").assertIsDisplayed()
        compose.onNode(player).assertDoesNotExist()
        assertTrue(playback.isActive(postId))
    }

    @Test
    fun openInBrowserOnThePlaceholderOpensTheLinkAndStopsThePlayback() {
        val playback = MediaPlayback()
        val opened = mutableListOf<String>()
        showPost(EmbedPolicy.Ask, playback, opened)
        compose.onNode(card).performClick()
        compose.onNodeWithText("Otwórz w przeglądarce").performClick()
        compose.waitForIdle()
        assertEquals(listOf(url), opened)
        assertFalse(playback.isActive(postId))
        compose.onNode(card).assertIsDisplayed()
    }

    @Test
    fun neverOpensTheLinkAtTheTapWithNoPlaceholderNoPlayerAndNoPlayback() {
        val playback = MediaPlayback()
        val opened = mutableListOf<String>()
        showPost(EmbedPolicy.Never, playback, opened)
        compose.onNode(hasContentDescription("Otwórz film w przeglądarce: youtu.be") and hasClickAction()).performClick()
        settle()
        assertEquals(listOf(url), opened)
        compose.onAllNodesWithText("Odtwórz").assertCountEquals(0)
        compose.onNode(player).assertDoesNotExist()
        assertFalse(playback.isActive(postId))
    }

    @Test
    fun aPlayingPlayerScrolledOutOfAColumnEndsItsPlaybackAndTheCardIsBack() {

        val playback = MediaPlayback()
        lateinit var scroll: ScrollState
        lateinit var scope: CoroutineScope
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(LocalEmbedPolicy provides EmbedPolicy.Always, LocalUriHandler provides recordingHandler(mutableListOf())) {
                    scroll = rememberScrollState()
                    scope = rememberCoroutineScope()
                    Column(Modifier.height(300.dp).verticalScroll(scroll)) {
                        PlayableMedia(preview, postId, playback)
                        Spacer(Modifier.height(3000.dp))
                    }
                }
            }
        }
        compose.onNode(card).performClick()
        settle()
        assertTrue(playback.isActive(postId))
        compose.runOnIdle { scope.launch { scroll.scrollTo(scroll.maxValue) } }
        settle()
        assertFalse(playback.isActive(postId), "scrolled out of view: the playback ends")
    }

    @Test
    fun aPlayingPlayerScrolledOutOfALazyColumnEndsItsPlayback() {
        val playback = MediaPlayback()
        lateinit var scope: CoroutineScope
        lateinit var state: LazyListState
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(LocalEmbedPolicy provides EmbedPolicy.Always, LocalUriHandler provides recordingHandler(mutableListOf())) {
                    state = rememberLazyListState()
                    scope = rememberCoroutineScope()
                    LazyColumn(Modifier.height(300.dp), state = state) {
                        item { PlayableMedia(preview, postId, playback) }
                        item { Spacer(Modifier.height(3000.dp)) }
                    }
                }
            }
        }
        compose.onNode(card).performClick()
        settle()
        assertTrue(playback.isActive(postId))
        compose.runOnIdle { scope.launch { state.scrollToItem(1) } }
        settle()
        assertFalse(playback.isActive(postId), "scrolled away: the playback ends")
    }
}
