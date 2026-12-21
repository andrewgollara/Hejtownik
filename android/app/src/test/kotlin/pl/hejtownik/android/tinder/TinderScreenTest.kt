package pl.hejtownik.android.tinder

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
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
import pl.hejtownik.android.ui.tinder.TinderActions
import pl.hejtownik.android.ui.tinder.MatchSheetContent
import pl.hejtownik.android.ui.tinder.TinderContent
import pl.hejtownik.core.repo.SessionStep
import pl.hejtownik.core.repo.RefusalCause
import pl.hejtownik.core.words.MatchLevel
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

    private val anna = TinderCard("anna_test", "Gwiazdor", null, MatchLevel.Strong, listOf("rower", "kawa"))
    private val bartek = TinderCard("bartek_test", null, null, MatchLevel.Some, emptyList())

    private fun ready(vararg cards: TinderCard, canUndo: Boolean = false, matches: List<TinderMatch> = emptyList(), hasPasses: Boolean = false, notice: TinderNotice? = null, canSearchFurther: Boolean = false) =
        TinderUiState(load = TinderLoad.Ready, deck = cards.toList(), matches = matches, canUndo = canUndo, hasPasses = hasPasses, notice = notice, canSearchFurther = canSearchFurther)

    private fun show(state: TinderUiState, actions: TinderActions = TinderActions(), reduced: Boolean = false) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            CompositionLocalProvider(LocalReducedMotion provides reduced) { Surface { TinderContent(state = state, actions = actions, onBack = {}) } }
        }
    }



    @Test
    fun theCardShowsNameRankLevelAndSharedWordsButNoNumber() {
        show(ready(anna, bartek))
        compose.onNodeWithText("anna_test", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Gwiazdor", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Bardzo podobne słowa", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Wspólne słowa", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("rower", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("bartek_test", useUnmergedTree = true).assertDoesNotExist()
        compose.onAllNodesWithText("%", substring = true, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun aCardWithoutSharedWordsHasNoChipsHeading() {
        show(ready(bartek))
        compose.onNodeWithText("Trochę wspólnych słów", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("Wspólne słowa", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun aCardOfAnActivityOrderedDeckNamesNoLevelNeitherOnScreenNorForTalkBack() {
        val plain = TinderCard("celina_test", "Gwiazdor", null, null, emptyList())
        show(ready(plain))
        compose.onNodeWithText("celina_test", useUnmergedTree = true).assertIsDisplayed()
        for (label in listOf("Bardzo podobne słowa", "Podobne słowa", "Trochę wspólnych słów")) compose.onAllNodesWithText(label, useUnmergedTree = true).assertCountEquals(0)
        compose.onNode(hasContentDescription("celina_test, ranga Gwiazdor")).assertExists()
    }

    @Test
    fun theFooterSaysWhatIsReadAndThatNothingIsWritten() {
        show(ready(anna))
        compose.onNodeWithText("Pobiera publiczne wpisy z Hejto", substring = true).assertIsDisplayed()
        compose.onNodeWithText("tylko tu zapisane", substring = true).assertIsDisplayed()
    }

    @Test
    fun theCardIsOneNodeThatReadsNameRankLevelAndWordsWithoutANumber() {
        show(ready(anna))
        val text = compose.onNode(hasContentDescription("anna_test", substring = true)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().joinToString(" ")
        assertTrue("Gwiazdor" in text && "Bardzo podobne słowa" in text && "rower, kawa" in text, text)
        assertTrue(text.none { it.isDigit() }, text)
    }



    @Test
    fun theButtonsMatchAndPassAndUndoIsOffUntilThereIsSomethingToTakeBack() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }, onUndo = { calls += "undo" }))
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
    fun aShortDragDoesNotDecide() {
        val calls = mutableListOf<String>()
        show(ready(anna), TinderActions(onMatch = { calls += "match" }, onPass = { calls += "pass" }))
        compose.onNode(hasContentDescription("anna_test", substring = true)).performTouchInput { swipeRight(startX = centerX, endX = centerX + 20f, durationMillis = 600) }
        compose.waitForIdle()
        assertTrue(calls.isEmpty(), "a nudge is not a decision: $calls")
    }

    @Test
    fun talkBackGetsTheSameActionsOnTheCard() {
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
        show(ready(anna, matches = listOf(TinderMatch("anna_test", null, null, emptyList()))))
        assertTouchTarget("star", compose.onNode(hasContentDescription("Dopasowania: 1") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
        compose.onNode(hasContentDescription("Dopasowania: 1")).performClick()
        assertTouchTarget("forget one", compose.onNode(hasContentDescription("Usuń dopasowanie: anna_test") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
        assertTouchTarget("forget all", compose.onNode(hasText("Usuń dopasowania i odrzucone") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)))
    }



    private fun sheet(posts: TinderPosts, actions: TinderActions = TinderActions()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) {
            Surface { MatchSheetContent(TinderMatchSheet(TinderMatch("anna_test", null, "Gwiazdor", listOf("rower")), posts), actions) }
        }
    }

    @Test
    fun theMatchSheetNamesThePersonAndShowsTheLatestPostsAndTheWays() {
        val opened = mutableListOf<String>()
        sheet(
            TinderPosts.Loaded(listOf(TinderPost("wpis-a", "Pierwszy wpis", 1_000, listOf("rower")))),
            TinderActions(onOpenProfile = { opened += "profile:$it" }, onOpenPost = { opened += "post:$it" }),
        )
        compose.onNodeWithText("Dopasowanie: @anna_test").assertIsDisplayed()
        compose.onNodeWithText("Najnowsze wpisy").assertIsDisplayed()
        compose.onNodeWithText("Pierwszy wpis").performClick()
        compose.onNodeWithText("Otwórz profil").performClick()
        compose.onNodeWithText("Dalej").assertIsDisplayed()
        assertEquals(listOf("post:wpis-a", "profile:anna_test"), opened)
    }

    @Test
    fun theMatchSheetSaysWhenThereAreNoPosts() {
        sheet(TinderPosts.Empty)
        compose.onNodeWithText("Ta osoba nie ma publicznych wpisów").assertIsDisplayed()
    }

    @Test
    fun theMatchSheetSaysWhenThereIsNoConnectionAndRetries() {
        var retried = 0
        sheet(TinderPosts.Offline, TinderActions(onRetryPosts = { retried++ }))
        compose.onNodeWithText("Brak połączenia").assertIsDisplayed()
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun theMatchesListShowsNamesAndEachCanBeForgotten() {
        val forgotten = mutableListOf<String>()
        val matches = listOf(TinderMatch("anna_test", null, null, emptyList()), TinderMatch("celina_test", null, "Gwiazdor", listOf("rower")))
        show(ready(bartek, matches = matches), TinderActions(onForgetMatch = { forgotten += it }))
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
    fun theEndOfTheDeckOffersRejectedAgainAndFurtherSearch() {
        var again = 0
        var further = 0
        show(ready(hasPasses = true, canSearchFurther = true), TinderActions(onShowRejectedAgain = { again++ }, onSearchFurther = { further++ }))
        compose.onNodeWithText("Na razie to wszyscy").assertIsDisplayed()
        compose.onNodeWithText("Pokaż odrzuconych jeszcze raz").performClick()
        compose.onNodeWithText("Szukaj dalej").performClick()
        assertEquals(1, again)
        assertEquals(1, further)
    }

    @Test
    fun theEndOfTheDeckWithNoRejectedHasNoButtonForThem() {
        show(ready())
        compose.onNodeWithText("Na razie to wszyscy").assertIsDisplayed()
        compose.onNodeWithText("Pokaż odrzuconych jeszcze raz").assertDoesNotExist()
        compose.onNodeWithText("Szukaj dalej").assertDoesNotExist()
    }

    @Test
    fun aNoticeWithATimeNamesTheReasonAndWhenReadingResumes() {
        val cases = mapOf(
            TinderNoticeKind.RateLimited to "Hejto prosiło o przerwę; wznowię czytanie po ",
            TinderNoticeKind.DailyCap to "Dzienny limit czytania Hejto wyczerpany; wznowię po ",
            TinderNoticeKind.Refused to "Hejto nie odpowiedziało jak zwykle; wznowię czytanie po ",
            TinderNoticeKind.RefusedSeveral to "Hejto odmówiło kilku zapytań; wznowię czytanie po ",
            TinderNoticeKind.Cooldown to "Czytanie Hejto wznowię po ",
        )
        var notice by mutableStateOf(TinderNotice(TinderNoticeKind.Cooldown, 1_800_000_000_000))
        compose.setContent { HejtownikTheme(dynamicColor = false) { Surface { TinderContent(state = ready(notice = notice), actions = TinderActions(), onBack = {}) } } }
        for ((kind, prefix) in cases) {
            notice = TinderNotice(kind, 1_800_000_000_000)
            compose.waitForIdle()
            compose.onNode(hasText(prefix, substring = true)).assertIsDisplayed()
        }
    }

    @Test
    fun aNoticeNamesTheEndpointAndStatusThatCausedTheCooldown() {
        var notice by mutableStateOf(TinderNotice(TinderNoticeKind.Refused, refusal = RefusalCause("/post-comments", 403)))
        compose.setContent { HejtownikTheme(dynamicColor = false) { Surface { TinderContent(state = ready(anna, notice = notice), actions = TinderActions(), onBack = {}) } } }
        compose.onNodeWithText("Hejto nie odpowiedziało jak zwykle; wracam jutro (Hejto odmówiło: 403 na /post-comments)").assertIsDisplayed()
        notice = TinderNotice(TinderNoticeKind.Refused, refusal = RefusalCause("/posts", 0))
        compose.waitForIdle()
        compose.onNodeWithText("Hejto nie odpowiedziało jak zwykle; wracam jutro (Hejto odmówiło na /posts)").assertIsDisplayed()
    }

    @Test
    fun everyNoticeSaysItInPlainPolish() {
        val cases = mapOf(
            TinderNoticeKind.ColdStart to "Masz mało własnych słów. Talia opiera się na tym, co obserwujesz i lubisz.",
            TinderNoticeKind.NoWords to "Brak słów do porównania; kolejność z aktywności społeczności",
            TinderNoticeKind.Offline to "Brak połączenia; pokazuję zapisane osoby",
            TinderNoticeKind.RateLimited to "Hejto prosi o przerwę",
            TinderNoticeKind.DailyCap to "Na dziś dosyć czytania Hejto",
            TinderNoticeKind.Refused to "Hejto nie odpowiedziało jak zwykle; wracam jutro",
            TinderNoticeKind.RefusedSeveral to "Hejto odmówiło kilku zapytań; wracam jutro",
            TinderNoticeKind.Rejected to "Hejto nie przyjęło zapytań aplikacji; spróbuj później",
        )
        var notice by mutableStateOf(TinderNotice(TinderNoticeKind.ColdStart))
        compose.setContent { HejtownikTheme(dynamicColor = false) { Surface { TinderContent(state = ready(anna, notice = notice), actions = TinderActions(), onBack = {}) } } }
        for ((kind, text) in cases) {
            notice = TinderNotice(kind)
            compose.waitForIdle()
            compose.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun theBuildingStateNamesTheStepInWords() {
        show(TinderUiState(load = TinderLoad.Building(SessionStep.Searching, 0)))
        compose.onNodeWithText("Szukam osób").assertIsDisplayed()
        compose.onNodeWithText("Dopasuj").assertDoesNotExist()
    }

    @Test
    fun aFailedReadHasARetry() {
        var retried = 0
        show(TinderUiState(load = TinderLoad.Failed(TinderProblem.Server)), TinderActions(onRetry = { retried++ }))
        compose.onNodeWithText("Spróbuj ponownie").performClick()
        assertEquals(1, retried)
    }

    @Test
    fun aSignedOutPersonGetsAnExplanationAndNoCard() {
        show(TinderUiState(load = TinderLoad.NotSignedIn))
        compose.onNodeWithText("Zaloguj się").assertIsDisplayed()
        compose.onNodeWithText("Dopasuj").assertDoesNotExist()
    }
}
