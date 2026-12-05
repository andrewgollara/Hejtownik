package pl.hejtownik.android.ui.reactions

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.longClick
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
class ProfileTapAfterBoltTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val toggles = mutableListOf<Boolean>()
    private val profiles = mutableListOf<String>()
    private var shown = 0

    private val rows = flattenComments(sampleComments, emptySet())
    private val top: CommentRowUi = rows.first().let { it.copy(comment = it.comment.copy(liked = false, likesEnabled = true)) }
    private val nested: CommentRowUi = rows.first { it.railOwners.isNotEmpty() }
        .let { it.copy(comment = it.comment.copy(liked = false, likesEnabled = true)) }

    private val profileTargets = SemanticsMatcher("opens the author profile") {
        it.config.getOrNull(SemanticsActions.OnClick)?.label == "Otwórz profil autora"
    }

    @Composable
    private fun Comment(row: CommentRowUi, doubleTap: Boolean = true) {
        HejtownikTheme(look = HejtoLook.Default.copy(doubleTapLike = doubleTap)) {
            HejtoCommentItem(
                row = row,
                onLikeToggle = { _, wants -> toggles += wants },
                onToggleCollapse = {},
                onLinkClick = {},
                onShowReactions = { shown++ },
                onAuthorClick = { profiles += it },
                modifier = Modifier,
            )
        }
    }

    private fun bolt(): SemanticsNodeInteraction = compose.onNode(hasContentDescription("Piorunuj"))
    private fun avatar() = compose.onAllNodes(profileTargets)[0]
    private fun name() = compose.onAllNodes(profileTargets)[1]

    private fun assertProfileTargetsWork(row: CommentRowUi) {
        val before = profiles.size
        avatar().performClick()
        name().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(before + 2, profiles.size)
        assertEquals(List(2) { row.comment.authorName }, profiles.takeLast(2))
    }

    @Test
    fun aTapOnTheAvatarAndOnTheNameOpensTheProfileAndDoesNotLike() {
        compose.setContent { Comment(top) }
        assertProfileTargetsWork(top)
        assertTrue(toggles.isEmpty())
    }

    @Test
    fun afterARapidDoubleTapOnTheBoltTheProfileStillOpens() {
        compose.setContent { Comment(top) }
        bolt().performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(1_000)
        assertProfileTargetsWork(top)
        assertEquals(0, shown)
    }

    @Test
    fun afterTwoSeparateTapsOnTheBoltTheProfileStillOpens() {
        compose.setContent { Comment(top, doubleTap = false) }
        bolt().performClick()
        bolt().performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf(true, true), toggles)
        assertProfileTargetsWork(top)
    }

    @Test
    fun afterALongPressOnTheBoltTheProfileStillOpens() {
        compose.setContent { Comment(top) }
        bolt().performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(1, shown)
        assertTrue(toggles.isEmpty())
        assertProfileTargetsWork(top)
    }

    @Test
    fun inANestedReplyTheProfileOpensAlsoAfterTheBolt() {
        compose.setContent { Comment(nested) }
        bolt().performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(1_000)
        bolt().performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000)
        assertProfileTargetsWork(nested)
    }

    @Test
    fun aCardAuthorOpensTheProfileAfterTheBoltWasDoubleTappedAndLongPressed() {
        val card: PostCardUi = samplePosts.first().copy(liked = false, likesEnabled = true)
        compose.setContent {
            HejtownikTheme(look = HejtoLook.Default.copy(doubleTapLike = true)) {
                HejtoPostCard(
                    post = card,
                    onClick = {},
                    onLikeToggle = { toggles += it },
                    onTagClick = {},
                    onLinkClick = {},
                    onAuthorClick = { profiles += "card" },
                    onShowReactions = { shown++ },
                )
            }
        }
        bolt().performTouchInput { doubleClick() }
        compose.mainClock.advanceTimeBy(1_000)
        bolt().performTouchInput { longClick() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onAllNodes(profileTargets)[0].performClick()
        compose.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("card"), profiles)
    }
}
