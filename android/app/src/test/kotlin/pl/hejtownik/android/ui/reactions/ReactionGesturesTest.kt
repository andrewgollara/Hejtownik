package pl.hejtownik.android.ui.reactions

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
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
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.PostCardUi
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.component.sampleComments
import pl.hejtownik.designsystem.component.samplePosts
import pl.hejtownik.designsystem.theme.HejtoLook
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ReactionGesturesTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private var toggles = mutableListOf<Boolean>()
    private var opened = 0
    private var shown = 0
    private val shownComments = mutableListOf<String>()

    private val card: PostCardUi = samplePosts.first().copy(liked = false, likesEnabled = true)
    private val comment: CommentRowUi = flattenComments(sampleComments, emptySet()).first { !it.comment.liked && it.comment.likesEnabled }
        .let { it.copy(comment = it.comment.copy(liked = false, likesEnabled = true)) }

    @Composable
    private fun Card(doubleTap: Boolean, post: PostCardUi = card, withReactions: Boolean = true) {
        HejtownikTheme(look = HejtoLook.Default.copy(doubleTapLike = doubleTap)) {
            HejtoPostCard(
                post = post,
                onClick = { opened++ },
                onLikeToggle = { toggles += it },
                onTagClick = {},
                onLinkClick = {},
                onShowReactions = if (withReactions) ({ shown++ }) else null,
                modifier = Modifier.testTag("card"),
            )
        }
    }

    @Composable
    private fun Comment(doubleTap: Boolean, row: CommentRowUi = comment) {
        HejtownikTheme(look = HejtoLook.Default.copy(doubleTapLike = doubleTap)) {
            HejtoCommentItem(
                row = row,
                onLikeToggle = { _, wants -> toggles += wants },
                onToggleCollapse = {},
                onLinkClick = {},
                onShowReactions = { shownComments += it },
                modifier = Modifier.testTag("comment"),
            )
        }
    }

    private fun bolt(): SemanticsNodeInteraction = compose.onNode(hasContentDescription("Piorunuj"))

    private fun customActionLabels(node: SemanticsNode): List<String> =
        listOfNotNull(if (SemanticsActions.OnLongClick in node.config) node.config[SemanticsActions.OnLongClick].label else null)

    private fun assertNoCustomActionsDuplicate(node: SemanticsNode) =
        assertTrue(SemanticsActions.CustomActions !in node.config || node.config[SemanticsActions.CustomActions].isEmpty())

    @Test
    fun aTapOnTheBoltTogglesAndDoesNotListWhoReacted() {
        compose.setContent { Card(doubleTap = false) }
        bolt().performClick()
        assertEquals(listOf(true), toggles)
        assertEquals(0, shown)
        assertEquals(0, opened)
    }

    @Test
    fun aLongPressOnTheBoltListsWhoReactedAndDoesNotToggle() {
        compose.setContent { Card(doubleTap = false) }
        bolt().performTouchInput { longClick() }
        assertEquals(1, shown)
        assertTrue(toggles.isEmpty())
        assertEquals(0, opened)
    }

    @Test
    fun theBoltHasTheTalkBackActionWhoReacted() {
        compose.setContent { Card(doubleTap = false) }
        val node = bolt().fetchSemanticsNode()
        assertEquals(listOf("Kto piorunuje"), customActionLabels(node))
        assertNoCustomActionsDuplicate(node)
        compose.runOnUiThread { node.config[SemanticsActions.OnLongClick].action!!.invoke() }
        assertEquals(1, shown)
    }

    @Test
    fun aBoltWithoutAListenerOrWithLikesSwitchedOffOffersNoAction() {
        compose.setContent { Card(doubleTap = false, withReactions = false) }
        assertTrue(customActionLabels(bolt().fetchSemanticsNode()).isEmpty())
    }

    @Test
    fun aLongPressOnTheCardListsWhoReactedAndDoesNotOpenIt() {
        compose.setContent { Card(doubleTap = false) }
        compose.onNodeWithTag("card").performTouchInput { longClick(centerLeft.copy(x = width * 0.3f, y = height * 0.15f)) }
        assertEquals(1, shown)
        assertEquals(0, opened)
        assertTrue(toggles.isEmpty())
    }

    @Test
    fun aTapOnTheCardStillOpensItAndAWithoutDoubleTapItDoesNotWait() {
        compose.setContent { Card(doubleTap = false) }
        compose.onNodeWithTag("card").performTouchInput { click(centerLeft.copy(x = width * 0.3f, y = height * 0.15f)) }
        compose.mainClock.advanceTimeBy(50)
        assertEquals(1, opened)
        assertEquals(0, shown)
    }

    @Test
    fun withDoubleTapLikeOnADoubleTapLikesAndALongPressStillListsWithoutOpening() {
        compose.setContent { Card(doubleTap = true) }
        compose.onNodeWithTag("card").performTouchInput { doubleClick(centerLeft.copy(x = width * 0.3f, y = height * 0.15f)) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(true), toggles)
        assertEquals(0, opened)
        assertEquals(0, shown)

        compose.onNodeWithTag("card").performTouchInput { longClick(centerLeft.copy(x = width * 0.3f, y = height * 0.15f)) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(1, shown)
        assertEquals(0, opened)
        assertEquals(listOf(true), toggles)
    }

    @Test
    fun aMaskedCardOrOneWithLikesOffHasNoLongPress() {
        compose.setContent { Card(doubleTap = false, post = card.copy(likesEnabled = false)) }
        compose.onNodeWithTag("card").performTouchInput { longClick(centerLeft.copy(x = width * 0.3f, y = height * 0.15f)) }
        assertEquals(0, shown)
    }

    @Test
    fun aLongPressOnACommentListsWhoReactedForThatComment() {
        compose.setContent { Comment(doubleTap = false) }
        compose.onNodeWithTag("comment").performTouchInput { longClick(centerLeft.copy(x = width * 0.3f, y = height * 0.5f)) }
        assertEquals(listOf(comment.comment.id), shownComments)
        assertTrue(toggles.isEmpty())
    }

    @Test
    fun aDoubleTapOnACommentLikesAndALongPressDoesNot() {
        compose.setContent { Comment(doubleTap = true) }
        compose.onNodeWithTag("comment").performTouchInput { doubleClick(centerLeft.copy(x = width * 0.3f, y = height * 0.5f)) }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(true), toggles)
        assertTrue(shownComments.isEmpty())
        compose.onNodeWithTag("comment").performTouchInput { longClick(centerLeft.copy(x = width * 0.3f, y = height * 0.5f)) }
        assertEquals(listOf(comment.comment.id), shownComments)
        assertEquals(listOf(true), toggles)
    }

    @Test
    fun theCommentBoltHasTheTalkBackAction() {
        compose.setContent { Comment(doubleTap = false) }
        val node = bolt().fetchSemanticsNode()
        assertEquals(listOf("Kto piorunuje"), customActionLabels(node))
        assertNoCustomActionsDuplicate(node)
    }

    @Test
    fun aCommentWithLikesOffHasNoListAction() {
        compose.setContent { Comment(doubleTap = false, row = comment.copy(comment = comment.comment.copy(likesEnabled = false))) }
        assertTrue(customActionLabels(bolt().fetchSemanticsNode()).isEmpty())
    }

    @Test
    fun aDeletedOrModeratedCommentHasNoLongPress() {
        val deleted = comment.copy(comment = comment.comment.copy(deletedNotice = "Usunięty"))
        compose.setContent { Comment(doubleTap = false, row = deleted) }
        compose.onNodeWithTag("comment").performTouchInput { longClick(centerLeft.copy(x = width * 0.3f, y = height * 0.5f)) }
        assertTrue(shownComments.isEmpty())
    }

    @Test
    fun aLongPressOnALinkInsideACommentDoesNotOpenTheList() {
        val linked = comment.copy(comment = comment.comment.copy(contentMarkdown = "[odnosnik](https://www.hejto.pl/wpis/x)"))
        compose.setContent { Comment(doubleTap = false, row = linked) }
        compose.onNodeWithText("odnosnik").performTouchInput { longClick() }
        assertTrue(shownComments.isEmpty())
    }

    @Test
    fun theCardKeepsItsKeyboardClickAndAClickActionWithALongPressHandler() {
        compose.setContent { Card(doubleTap = false) }
        compose.onNodeWithTag("card").assertHasClickAction()
        compose.onNodeWithTag("card").performClick()
        assertEquals(1, opened)
    }
}
