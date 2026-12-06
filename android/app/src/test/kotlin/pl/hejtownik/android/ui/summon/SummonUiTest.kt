package pl.hejtownik.android.ui.summon

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.summon.SummonPhase
import pl.hejtownik.android.summon.SummonUiState
import pl.hejtownik.core.repo.EngagedGroup
import pl.hejtownik.core.repo.EngagedPartial
import pl.hejtownik.designsystem.component.CommentRowUi
import pl.hejtownik.designsystem.component.HejtoCommentItem
import pl.hejtownik.designsystem.component.HejtoPostMoreMenu
import pl.hejtownik.designsystem.component.flattenComments
import pl.hejtownik.designsystem.component.sampleComments
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SummonUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val row: CommentRowUi = flattenComments(sampleComments, emptySet()).first()

    @Test
    fun aCommentMenuOffersTheEntryWithoutAnyOtherEntryAndItIsClickable() {
        var summoned = 0
        compose.setContent {
            HejtownikTheme { HejtoCommentItem(row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {}, onSummon = { summoned++ }) }
        }
        compose.onNodeWithContentDescription("Więcej opcji komentarza").performClick()
        compose.onNodeWithText("Wygeneruj do wołacza").assertIsDisplayed().performClick()
        assertEquals(1, summoned)
    }

    @Test
    fun aCommentWithoutTheCallbackHasNoMenuAtAll() {
        compose.setContent { HejtownikTheme { HejtoCommentItem(row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {}) } }
        compose.onNodeWithContentDescription("Więcej opcji komentarza").assertDoesNotExist()
    }

    @Test
    fun theCommentMenuListsTheEntryNextToDeleteAndReport() {
        compose.setContent {
            HejtownikTheme {
                HejtoCommentItem(row = row, onLikeToggle = { _, _ -> }, onToggleCollapse = {}, onLinkClick = {}, onReport = {}, onDelete = {}, onSummon = {})
            }
        }
        compose.onNodeWithContentDescription("Więcej opcji komentarza").performClick()
        compose.onNodeWithText("Usuń komentarz").assertIsDisplayed()
        compose.onNodeWithText("Zgłoś komentarz").assertIsDisplayed()
        compose.onNodeWithText("Wygeneruj do wołacza").assertIsDisplayed()
    }

    @Test
    fun thePostMenuOffersTheEntryEvenWhenItIsTheOnlyOne() {
        var summoned = 0
        compose.setContent { HejtownikTheme { HejtoPostMoreMenu(favorited = false, followed = false, onSummon = { summoned++ }) } }
        compose.onNodeWithContentDescription("Więcej opcji wpisu").performClick()
        compose.onNodeWithText("Wygeneruj do wołacza").performClick()
        assertEquals(1, summoned)
    }

    private fun content(state: SummonUiState, onCopy: (String) -> Unit = {}, onToggle: (EngagedGroup) -> Unit = {}) = compose.setContent {
        HejtownikTheme { SummonContent(state, onToggle, onStart = {}, onCancel = {}, onBack = {}, onCopy = onCopy, onShare = {}, onClose = {}) }
    }

    @Test
    fun choosingShowsThreeGroupsAndGenerateIsOffWithNoneChosen() {
        val toggled = mutableListOf<EngagedGroup>()
        content(SummonUiState(groups = emptySet()), onToggle = { toggled += it })
        compose.onNodeWithText("Generuj").assertIsNotEnabled()
        compose.onNodeWithText("Osoby, które skomentowały").performClick()
        compose.onNodeWithText("Osoby, które dały piorun wpisowi").assertIsDisplayed()
        compose.onNodeWithText("Osoby, które dały piorun komentarzom").assertIsDisplayed()
        assertEquals(listOf(EngagedGroup.Commenters), toggled)
    }

    @Test
    fun aResultShowsTheCountAndCopiesEachPartWithItsOwnTalkBackName() {
        val copied = mutableListOf<String>()
        content(SummonUiState(phase = SummonPhase.Done, count = 4, strings = listOf("@a_b @c", "@d-e @f.g"), partial = EngagedPartial.RequestCap), onCopy = { copied += it })
        compose.onNodeWithText("Osób: 4").assertIsDisplayed()
        compose.onNodeWithText("Część 2 z 2").assertIsDisplayed()
        compose.onNodeWithText("Wynik jest niepełny: osiągnięto limit zapytań.").assertIsDisplayed()
        compose.onNode(hasContentDescription("Udostępnij część 1")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Kopiuj część 2")).performClick()
        assertEquals(listOf("@d-e @f.g"), copied)
        compose.onNodeWithText("Skopiowano").assertIsDisplayed()
    }

    @Test
    fun aSingleStringHasNoPartLabelAndNobodyEngagedSaysSo() {
        content(SummonUiState(phase = SummonPhase.Done, count = 1, strings = listOf("@a")))
        compose.onNodeWithText("Część 1 z 1").assertDoesNotExist()
        compose.onNode(hasContentDescription("Kopiuj")).assertIsDisplayed()
    }

    @Test
    fun nobodyEngagedShowsTheEmptyNote() {
        content(SummonUiState(phase = SummonPhase.Done))
        compose.onNodeWithText("Nikogo do wywołania", substring = true).assertIsDisplayed()
    }
}
