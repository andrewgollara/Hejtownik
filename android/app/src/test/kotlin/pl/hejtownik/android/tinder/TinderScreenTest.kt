package pl.hejtownik.android.tinder

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.ui.tinder.TinderActions
import pl.hejtownik.android.ui.tinder.TinderContent
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class TinderScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val anna = TinderCard("anna_test", "anna_test", "Gwiazda", null, "Cześć, co słychać u Ciebie?")
    private val bartek = TinderCard("bartek_test", "bartek_test", null, null, "Do jutra")

    private fun ready(vararg cards: TinderCard, canUndo: Boolean = false, matches: List<TinderMatch> = emptyList(), hasPasses: Boolean = false, justMatched: TinderCard? = null) =
        TinderUiState(load = TinderLoad.Ready, deck = cards.toList(), matches = matches, canUndo = canUndo, hasPasses = hasPasses, justMatched = justMatched)

    private fun show(state: TinderUiState, actions: TinderActions = TinderActions(), reduced: Boolean = false) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalReducedMotion provides reduced) { Surface { TinderContent(state = state, actions = actions, onBack = {}) } }
        }
    }

    @Test
    fun theCardShowsNameRankAndTheLastMessage() {
        show(ready(anna, bartek))
        compose.onNodeWithText("anna_test", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Gwiazda", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Cześć, co słychać u Ciebie?", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("bartek_test", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun theScreenSaysPlainlyItIsAJokeAndNothingIsSent() {
        show(ready(anna))
        compose.onNode(hasText("żart", substring = true) and hasText("nic", substring = true, ignoreCase = true)).assertIsDisplayed()
    }

    @Test
    fun theButtonsMatchAndPassAndUndoIsOffUntilThereIsSomethingToTakeBack() {
        val calls = mutableListOf<String>()
        show(
            ready(anna),
            TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }, onUndo = { calls += "undo" }),
        )
        compose.onNodeWithText("Dopasuj").assertIsEnabled().performClick()
        compose.onNodeWithText("Odrzuć").assertIsEnabled().performClick()
        compose.onNodeWithText("Cofnij").assertIsNotEnabled()
        assertEquals(listOf("match", "pass"), calls)
    }

    @Test
    fun undoWorksWhenThereIsSomethingToTakeBack() {
        var undone = 0
        show(ready(anna, canUndo = true), TinderActions(onUndo = { undone++ }))
        compose.onNodeWithText("Cofnij").assertIsEnabled().performClick()
        assertEquals(1, undone)
    }

    @Test
    fun swipingRightMatchesAndSwipingLeftPasses() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }))
        compose.onNode(hasContentDescription("anna_test", substring = true)).performTouchInput { swipeRight() }
        compose.waitForIdle()
        assertEquals(listOf("match"), calls)
        compose.onNode(hasContentDescription("anna_test", substring = true)).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(listOf("match", "pass"), calls)
    }

    @Test
    fun withAnimationsOffASwipeStillDecides() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }), reduced = true)
        compose.onNode(hasContentDescription("anna_test", substring = true)).performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(listOf("pass"), calls)
    }

    @Test
    fun withAnimationsOffTheDecisionFiresWithinAFrameAndTheCardDoesNotTilt() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }), reduced = true)
        val card = compose.onNode(hasContentDescription("anna_test", substring = true))
        val restingHeight = card.fetchSemanticsNode().boundsInRoot.height
        card.performTouchInput {
            down(center)
            moveBy(Offset(width * 0.2f, 0f))
        }
        assertEquals(restingHeight, card.fetchSemanticsNode().boundsInRoot.height, "a dragged card is not rotated")
        compose.mainClock.autoAdvance = false
        card.performTouchInput {
            moveBy(Offset(width * 0.2f, 0f))
            up()
        }
        compose.mainClock.advanceTimeByFrame()
        assertEquals(listOf("match"), calls, "decided within one frame: no fly-out to wait for")
    }

    @Test
    fun aFastFlickThatBarelyMovedDoesNotDecide() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }))
        compose.onNode(hasContentDescription("anna_test", substring = true)).performTouchInput {
            swipeRight(startX = centerX, endX = centerX + width * 0.03f, durationMillis = 20)
        }
        compose.waitForIdle()
        assertTrue(calls.isEmpty(), "a twitch is not a decision: $calls")
    }

    @Test
    fun aShortDragDoesNotDecide() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }))
        compose.onNode(hasContentDescription("anna_test", substring = true)).performTouchInput { swipeRight(startX = centerX, endX = centerX + 20f, durationMillis = 600) }
        compose.waitForIdle()
        assertTrue(calls.isEmpty(), "a nudge is not a decision: $calls")
    }

    @Test
    fun talkBackGetsTheSameThreeActionsOnTheCard() {
        val calls = mutableListOf<String>()
        show(ready(anna, canUndo = true), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }, onUndo = { calls += "undo" }))
        val card = compose.onNode(hasContentDescription("anna_test", substring = true)).fetchSemanticsNode()
        val actions = card.config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Dopasuj", "Odrzuć", "Cofnij"), actions.map { it.label })
        compose.runOnUiThread { actions.forEach { it.action() } }
        assertEquals(listOf("match", "pass", "undo"), calls)
    }

    @Test
    fun talkBackOffersNoUndoWhenThereIsNothingToTakeBack() {
        show(ready(anna))
        val card = compose.onNode(hasContentDescription("anna_test", substring = true)).fetchSemanticsNode()
        assertEquals(listOf("Dopasuj", "Odrzuć"), card.config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label })
    }

    @Test
    fun theCardIsOneNodeThatReadsNameRankAndMessage() {
        show(ready(anna))
        val text = compose.onNode(hasContentDescription("anna_test", substring = true)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
        assertTrue("Gwiazda" in text && "Cześć, co słychać u Ciebie?" in text, text)
    }

    private fun assertTouchTarget(label: String, node: SemanticsNodeInteraction) {
        val minimum = with(compose.density) { 48.dp.toPx() }
        val bounds = node.fetchSemanticsNode().boundsInRoot
        assertTrue(bounds.height >= minimum - 1f && bounds.width >= minimum - 1f, "$label is ${bounds.width} x ${bounds.height} px, the minimum is $minimum")
    }

    @Test
    fun theButtonsAreAtLeastTheMinimumTouchTarget() {
        show(ready(anna, canUndo = true))
        for (label in listOf("Dopasuj", "Odrzuć", "Cofnij")) {
            assertTouchTarget(label, compose.onNode(hasText(label) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
        }
    }

    @Test
    fun theTopBarStarAndTheMatchListButtonsAreAtLeastTheMinimumTouchTarget() {
        val matches = listOf(TinderMatch("anna_test", null))
        show(ready(anna, matches = matches))
        assertTouchTarget("star", compose.onNode(hasContentDescription("Dopasowania: 1") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
        compose.onNode(hasContentDescription("Dopasowania: 1")).performClick()
        assertTouchTarget("forget one", compose.onNode(hasContentDescription("Usuń dopasowanie: anna_test") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
        assertTouchTarget("forget all", compose.onNode(hasText("Usuń dopasowania i odrzucone") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
    }

    @Test
    fun aMatchGetsItsMomentWhichSaysNothingWasSentAndCanBeClosed() {
        var closed = 0
        show(ready(bartek, justMatched = anna), TinderActions(onDismissMatch = { closed++ }))
        compose.onNodeWithText("To match!").assertIsDisplayed()
        compose.onNode(hasText("anna_test", substring = true) and hasText("nic", substring = true, ignoreCase = true)).assertIsDisplayed()
        compose.onNodeWithText("Super").performClick()
        assertEquals(1, closed)
    }

    @Test
    fun theMatchesListShowsNamesAndEachCanBeForgotten() {
        val forgotten = mutableListOf<String>()
        show(ready(bartek, matches = listOf(TinderMatch("anna_test", null), TinderMatch("celina_test", null))), TinderActions(onForgetMatch = { forgotten += it }))
        compose.onNodeWithContentDescription("Dopasowania: 2").performClick()
        compose.onNodeWithText("anna_test").assertIsDisplayed()
        compose.onNodeWithText("celina_test").assertIsDisplayed()
        compose.onNodeWithContentDescription("Usuń dopasowanie: celina_test").performClick()
        assertEquals(listOf("celina_test"), forgotten)
    }

    @Test
    fun anEmptyMatchesListSaysSo() {
        show(ready(bartek))
        compose.onNodeWithContentDescription("Dopasowania: 0").performClick()
        compose.onNodeWithText("Jeszcze nikogo nie dopasowano.").assertIsDisplayed()
    }

    @Test
    fun theEndOfTheDeckOffersTheRejectedAgainWhenThereAreSome() {
        var again = 0
        show(ready(hasPasses = true), TinderActions(onShowRejectedAgain = { again++ }))
        compose.onNodeWithText("To już wszyscy").assertIsDisplayed()
        compose.onNodeWithText("Pokaż odrzuconych jeszcze raz").performClick()
        assertEquals(1, again)
    }

    @Test
    fun theEndOfTheDeckWithNoRejectedHasNoButtonForThem() {
        show(ready())
        compose.onNodeWithText("To już wszyscy").assertIsDisplayed()
        compose.onNodeWithText("Pokaż odrzuconych jeszcze raz").assertDoesNotExist()
    }

    @Test
    fun withoutKnownAccessThePersonIsSentToTheMessages() {
        var opened = 0
        show(TinderUiState(load = TinderLoad.NeedsMessages), TinderActions(onOpenMessages = { opened++ }))
        compose.onNodeWithText("Najpierw Wiadomości").assertIsDisplayed()
        compose.onNodeWithText("Otwórz Wiadomości").performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aFailedReadHasARetry() {
        var retried = 0
        show(TinderUiState(load = TinderLoad.Failed(FeedError.Network)), TinderActions(onRetry = { retried++ }))
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun whileLoadingNoCardAndNoButtonsAreDrawn() {
        show(TinderUiState(load = TinderLoad.Loading))
        compose.onNodeWithText("Dopasuj").assertDoesNotExist()
    }
}
