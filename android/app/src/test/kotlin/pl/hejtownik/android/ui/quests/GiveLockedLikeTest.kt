package pl.hejtownik.android.ui.quests

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.PostCardUi
import pl.hejtownik.designsystem.component.samplePosts
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class GiveLockedLikeTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val locked = samplePosts[0].copy(liked = true, likeLocked = true)
    private val free = samplePosts[1].copy(liked = false, likeLocked = false)

    private val taps = mutableListOf<Boolean>()

    private fun show(vararg cards: PostCardUi) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            Column {
                for (card in cards) {
                    HejtoPostCard(post = card, onClick = {}, onLikeToggle = { taps += it }, onTagClick = {}, onLinkClick = {})
                }
            }
        }
    }

    @Test
    fun aLockedPillSaysYouGaveAPiorunAndIsDisabledForTalkBack() {
        show(locked)
        val pill = compose.onNodeWithContentDescription("Dałeś piorun")
        pill.assert(SemanticsMatcher("disabled for accessibility") { SemanticsProperties.Disabled in it.config })
        pill.assert(SemanticsMatcher("still checked") { it.config.getOrNull(SemanticsProperties.ToggleableState) == androidx.compose.ui.state.ToggleableState.On })
    }

    @Test
    fun aLockedPillStaysAFortyEightDpTarget() {
        show(locked)
        compose.onNodeWithContentDescription("Dałeś piorun").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
    }

    @Test
    fun tappingALockedPillSendsNothing() {
        show(locked)
        compose.onNodeWithContentDescription("Dałeś piorun").performClick()
        compose.onNodeWithContentDescription("Dałeś piorun").performClick()
        assertEquals(emptyList<Boolean>(), taps)
    }

    @Test
    fun aDoubleTapOnALockedCardSendsNothing() {
        show(locked)
        compose.onNodeWithContentDescription("Dałeś piorun").performTouchInput { doubleClick() }
        compose.onNodeWithText(locked.title, substring = true).performTouchInput { doubleClick() }
        assertEquals(emptyList<Boolean>(), taps)
    }

    @Test
    fun aPillThatWasNotGivenStillWorksAndIsNotLocked() {
        show(free)
        compose.onNodeWithContentDescription("Dałeś piorun").assertDoesNotExist()
        compose.onNodeWithContentDescription("Piorunuj").performClick()
        assertEquals(listOf(true), taps)
    }

    @Test
    fun theLockIsOnlyAskedOfALikedCard() {

        show(free.copy(likeLocked = true))
        compose.onNodeWithContentDescription("Dałeś piorun").assertDoesNotExist()
        compose.onNodeWithContentDescription("Piorunuj").performClick()
        assertEquals(listOf(true), taps)
    }
}
