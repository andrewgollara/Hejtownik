package pl.hejtownik.android.ui.detail

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import java.util.concurrent.atomic.AtomicInteger
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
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
import pl.hejtownik.android.detail.testComment
import pl.hejtownik.android.detail.toCommentTree
import pl.hejtownik.android.feed.TestNow
import pl.hejtownik.android.feed.TestRelativeTimeStrings
import java.time.ZoneId
import pl.hejtownik.android.media.commentEmbedsOf
import pl.hejtownik.android.media.MediaPlayback
import pl.hejtownik.android.media.playbackId
import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.android.ui.media.LocalEmbedPolicy
import pl.hejtownik.android.ui.media.PlayableMedia
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommentEmbedUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val card = hasText("youtu.be", substring = true) and hasClickAction()

    private fun comment(id: String, text: String) = CommentUi(
        id = id, authorName = "kasia", authorAvatarUrl = null, timeLabel = "1 min", contentMarkdown = text,
        likeCount = 0, liked = false, depth = 0, media = commentEmbedsOf(text),
    )

    private fun show(policy: EmbedPolicy, playback: MediaPlayback, opened: MutableList<String> = mutableListOf(), vararg comments: CommentUi) {
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        compose.setContent {
            HejtownikTheme {
                CompositionLocalProvider(LocalEmbedPolicy provides policy, LocalUriHandler provides handler) {
                    Column {
                        for (row in flattenComments(comments.toList(), emptySet())) {
                            HejtoCommentItem(
                                row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {},
                                mediaContent = { media, number -> PlayableMedia(media, playbackId("post", "comment:${row.comment.id}|${media.key}"), playback, number = number) },
                            )
                        }
                    }
                }
            }
        }
    }

    @Test
    fun askShowsAPreviewCardAtFirstAndOnlyTheTapAsksWithBothButtons() {
        val playback = MediaPlayback()
        show(EmbedPolicy.Ask, playback, comments = arrayOf(comment("c1", "https://youtu.be/dQw4w9WgXcQ")))
        compose.onAllNodesWithText("Odtwórz").assertCountEquals(0)
        compose.onNode(card).performClick()
        compose.onNodeWithText("Odtwórz").assertIsDisplayed()
        compose.onNodeWithText("Otwórz w przeglądarce").assertIsDisplayed()
    }

    @Test
    fun neverOpensTheBrowserAndStartsNoPlayback() {
        val playback = MediaPlayback()
        val opened = mutableListOf<String>()
        show(EmbedPolicy.Never, playback, opened, comment("c1", "https://youtu.be/dQw4w9WgXcQ"))
        compose.onNode(card).performClick()
        assertEquals(listOf("https://youtu.be/dQw4w9WgXcQ"), opened)
        assertTrue(!playback.isActive(playbackId("post", "comment:c1|link:https://youtu.be/dQw4w9WgXcQ")))
    }

    @Test
    fun startingASecondVideoEndsTheFirstSoOnlyOnePlaysAcrossTheThread() {
        val playback = MediaPlayback()
        show(EmbedPolicy.Ask, playback, comments = arrayOf(comment("c1", "https://youtu.be/aaaaaaaaaaa"), comment("c2", "https://youtu.be/bbbbbbbbbbb")))
        val first = playbackId("post", "comment:c1|link:https://youtu.be/aaaaaaaaaaa")
        val second = playbackId("post", "comment:c2|link:https://youtu.be/bbbbbbbbbbb")
        compose.onAllNodes(card)[0].performClick()
        assertTrue(playback.isActive(first))

        compose.onAllNodes(card)[0].performClick()
        assertTrue(playback.isActive(second))
        assertTrue(!playback.isActive(first))
    }

    @Test
    fun aCommentWithoutMediaOrWithoutASlotDrawsNoPlaceholder() {
        show(EmbedPolicy.Ask, MediaPlayback(), comments = arrayOf(comment("c1", "zwykły komentarz")))
        compose.onNodeWithText("zwykły komentarz").assertIsDisplayed()
        compose.onAllNodes(card).assertCountEquals(0)
    }

    @Test
    fun theCardIsAButtonThatSaysItPlaysAVideoAndTwoVideosAreNumbered() {
        show(EmbedPolicy.Ask, MediaPlayback(), comments = arrayOf(comment("c1", "https://youtu.be/aaaaaaaaaaa https://youtu.be/bbbbbbbbbbb")))
        compose.onNode(hasContentDescription("Odtwórz film: youtu.be (film 1)")).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)).assertHasClickAction()
        compose.onNode(hasContentDescription("Odtwórz film: youtu.be (film 2)")).assertHasClickAction()
    }

    @Test
    fun aSingleVideoIsNotNumbered() {
        show(EmbedPolicy.Ask, MediaPlayback(), comments = arrayOf(comment("c1", "https://youtu.be/aaaaaaaaaaa")))
        compose.onNode(hasContentDescription("Odtwórz film: youtu.be")).assertHasClickAction()
    }

    @Test
    fun nothingIsRequestedFromTheNetworkBeforeTheTapUnderAsk() {
        val requests = AtomicInteger()
        val interceptor = object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                requests.incrementAndGet()
                return chain.proceed()
            }
        }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext()).components { add(interceptor) }.build())
        show(EmbedPolicy.Ask, MediaPlayback(), comments = arrayOf(comment("c1", "https://youtu.be/dQw4w9WgXcQ")))
        compose.waitForIdle()
        assertEquals(0, requests.get(), "no picture is requested for the placeholder")
        compose.onNode(card).performClick()
        compose.onNodeWithText("Odtwórz").assertIsDisplayed()
        compose.waitForIdle()
        assertEquals(0, requests.get(), "the ask placeholder requests nothing either")
    }

    @Test
    fun aLinkInASpoilerMakesNoCardEvenUnderAlwaysPlay() {
        val playback = MediaPlayback()
        val opened = mutableListOf<String>()
        val spoiler = listOf(testComment("s", content = "||https://youtu.be/dQw4w9WgXcQ||"))
            .toCommentTree(TestNow, ZoneId.of("Europe/Warsaw"), TestRelativeTimeStrings, HashSet()).single()
        show(EmbedPolicy.Always, playback, opened, spoiler)
        compose.onAllNodes(card).assertCountEquals(0)
        compose.onAllNodesWithText("Odtwórz").assertCountEquals(0)
    }
}
