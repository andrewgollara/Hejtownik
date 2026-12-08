package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onRoot
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.media.MediaPlayback
import pl.hejtownik.android.media.commentEmbedsOf
import pl.hejtownik.android.ui.media.PlayableMedia
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommentEmbedScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(mode: ThemeMode) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { CommentWithEmbed() } } }
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("comment-embed-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Test
    fun commentEmbedLight() = capture(ThemeMode.Light)

    @Test
    fun commentEmbedDark() = capture(ThemeMode.Dark)
}

@Composable
private fun CommentWithEmbed() {
    val text = "https://youtu.be/dQw4w9WgXcQ"
    val comment = CommentUi(
        id = "c1", authorName = "kasia", authorAvatarUrl = null, timeLabel = "2 min temu", contentMarkdown = text,
        likeCount = 3, liked = false, depth = 0, media = commentEmbedsOf(text),
    )
    val playback = MediaPlayback()
    Column(Modifier.padding(HejtoSpacing.m)) {
        for (row in flattenComments(listOf(comment), emptySet())) {
            HejtoCommentItem(
                row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {},
                mediaContent = { media, number -> PlayableMedia(media, "post|comment:c1|${media.key}", playback, number = number) },
            )
        }
    }
}
