package pl.hejtownik.android.ui.detail

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.CommentUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.theme.HejtownikTheme

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class CommentOnlyInAppUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private fun comment(id: String, depth: Int, onlyInApp: Boolean, replies: List<CommentUi> = emptyList()) = CommentUi(
        id = id, authorName = "kasia", authorAvatarUrl = null, timeLabel = "1 min", contentMarkdown = "tekst $id",
        likeCount = 0, liked = false, depth = depth, replies = replies, replyCount = replies.size, onlyInApp = onlyInApp,
    )

    private fun show(vararg roots: CommentUi) {
        compose.setContent {
            HejtownikTheme {
                Column {
                    for (row in flattenComments(roots.toList(), emptySet())) {
                        HejtoCommentItem(row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {})
                    }
                }
            }
        }
    }

    @Test
    fun onlyTheReplyToAReplyCarriesTheMarker() {
        show(comment("a", 0, false, listOf(comment("b", 1, false, listOf(comment("c", 2, true))))))
        compose.onAllNodesWithText("widoczny tylko w aplikacji").assertCountEquals(1)
    }

    @Test
    fun aThreadTheSiteDrawsInFullHasNoMarker() {
        show(comment("a", 0, false, listOf(comment("b", 1, false))))
        compose.onAllNodesWithText("widoczny tylko w aplikacji").assertCountEquals(0)
    }
}
