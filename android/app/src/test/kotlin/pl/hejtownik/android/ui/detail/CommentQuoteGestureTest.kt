package pl.hejtownik.android.ui.detail

import android.app.Application
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.CommentRowUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.component.sampleComments
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommentQuoteGestureTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val shown = mutableListOf<String>()
    private val comment: CommentRowUi = flattenComments(sampleComments, emptySet()).first { it.comment.likesEnabled && it.comment.contentMarkdown.isNotBlank() }

    private fun show(onQuote: ((String, String, String) -> Unit)?) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                HejtoCommentItem(
                    row = comment,
                    onLikeToggle = { _, _ -> },
                    onToggleCollapse = {},
                    onLinkClick = {},
                    onShowReactions = { shown += it },
                    onQuote = onQuote,
                    modifier = Modifier.testTag("comment"),
                )
            }
        }
    }

    @Test
    fun aLongPressAboveTheTextStillListsWhoReacted() {
        show { _, _, _ -> }
        compose.onNodeWithTag("comment").performTouchInput { longClick(topLeft.copy(x = width * 0.05f, y = 4f)) }
        assertEquals(listOf(comment.comment.id), shown)
    }

    @Test
    fun withoutQuotingALongPressAnywhereListsWhoReacted() {
        show(null)
        compose.onNodeWithTag("comment").performTouchInput { longClick(center) }
        assertEquals(listOf(comment.comment.id), shown)
    }

    @Test
    fun aLongPressOnTheTextStartsTheSelectionAndDoesNotListWhoReacted() {
        show { _, _, _ -> }
        compose.onNodeWithTag("comment").performTouchInput { longClick(center) }
        assertEquals(emptyList(), shown)
    }
}
