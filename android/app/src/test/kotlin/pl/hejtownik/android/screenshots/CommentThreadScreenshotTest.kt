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
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.component.sampleComments
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommentThreadScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun capture(mode: ThemeMode) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { Thread() } } }
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("comment-thread-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Test
    fun commentThreadLight() = capture(ThemeMode.Light)

    @Test
    fun commentThreadDark() = capture(ThemeMode.Dark)
}

@Composable
private fun Thread() {
    Column(Modifier.padding(HejtoSpacing.m)) {
        for (row in flattenComments(sampleComments, emptySet()).take(5)) {
            HejtoCommentItem(
                row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {},
                onReply = { _, _ -> },
                authorBadge = when (row.comment.authorName) {
                    "jan_kowalski" -> "Autor wpisu"
                    "łucja" -> "Ty"
                    else -> null
                },
                onJumpToParent = {},
            )
        }
    }
}
