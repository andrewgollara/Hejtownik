package pl.hejtownik.android.ui.drafts

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.drafts.DraftsUiState
import pl.hejtownik.android.editor.DraftKind
import pl.hejtownik.android.editor.DraftRow
import pl.hejtownik.designsystem.theme.HejtownikTheme
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class DraftsScreenTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val now = 1_798_800_000_000L
    private val rows = listOf(
        DraftRow("post-edit:moj-wpis", DraftKind.PostEdit, "moj-wpis", "Poprawiony tekst", now - 5 * 60_000L, listOf("post-edit:moj-wpis")),
        DraftRow("post", DraftKind.NewPost, null, "Wpis w toku", now - 3 * 3_600_000L, listOf("post")),
        DraftRow("comment:ala-ma-kota", DraftKind.Comment, "ala-ma-kota", "Zgadzam się z przedmówcą", now - 2 * 86_400_000L, listOf("comment:ala-ma-kota")),
    )

    private fun show(state: DraftsUiState, actions: DraftsActions = DraftsActions()) = compose.setContent {
        HejtownikTheme(dynamicColor = false) { DraftsContent(state, actions, zone = ZoneId.of("Europe/Warsaw")) }
    }

    private fun loaded(vararg shown: DraftRow, confirm: Boolean = false) = DraftsUiState(loggedIn = true, rows = shown.toList(), now = now, confirmDeleteAll = confirm)

    @Test
    fun aRowSaysWhatTheDraftIsForItsFirstLineAndItsAge() {
        show(loaded(*rows.toTypedArray()))
        compose.onNodeWithText("Edycja wpisu: Moj wpis").assertExists()
        compose.onNodeWithText("Nowy wpis").assertExists()
        compose.onNodeWithText("Komentarz do wpisu: Ala ma kota").assertExists()
        compose.onNodeWithText("Poprawiony tekst").assertExists()
        compose.onNodeWithText("5 min temu").assertExists()
        compose.onNodeWithText("3 godz. temu").assertExists()
        compose.onNodeWithText("Szkice są tylko na tym telefonie. Nic stąd nie jest wysyłane.").assertExists()
    }

    @Test
    fun aTapOnARowOpensThatDraftAndNothingElse() {
        val opened = mutableListOf<String>()
        val deleted = mutableListOf<String>()
        show(loaded(*rows.toTypedArray()), DraftsActions(onOpen = { opened += it.id }, onDelete = { deleted += it }))
        compose.onNodeWithText("Zgadzam się z przedmówcą").performClick()
        assertEquals(listOf("comment:ala-ma-kota"), opened)
        assertTrue(deleted.isEmpty())
    }

    @Test
    fun theCrossOfARowNamesTheDraftAndDeletesOnlyIt() {
        val deleted = mutableListOf<String>()
        val opened = mutableListOf<String>()
        show(loaded(*rows.toTypedArray()), DraftsActions(onOpen = { opened += it.id }, onDelete = { deleted += it }))
        val cross = compose.onNodeWithContentDescription("Usuń szkic: Nowy wpis")
        cross.assertHasClickAction().assertHeightIsAtLeast(48.dp)
        cross.performClick()
        assertEquals(listOf("post"), deleted)
        assertTrue(opened.isEmpty())
    }

    @Test
    fun theRowAnnouncesItsTextsAsOneAndOffersToOpen() {
        show(loaded(rows[1]))
        compose.onNodeWithText("Wpis w toku", useUnmergedTree = false).assertHasClickAction().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun withNoDraftsTheScreenSaysSoAndOffersNoDeleteAll() {
        show(loaded())
        compose.onNodeWithText("Brak szkiców").assertExists()
        compose.onAllNodesWithText("Usuń wszystkie").assertCountEquals(0)
    }

    @Test
    fun aGuestIsAskedToLogInAndSeesNoDrafts() {
        var login = 0
        show(DraftsUiState(loggedIn = false), DraftsActions(onLogin = { login++ }))
        compose.onNodeWithText("Zaloguj się, aby zobaczyć swoje szkice.").assertExists()
        compose.onAllNodesWithText("Usuń wszystkie").assertCountEquals(0)
        compose.onNodeWithText("Zaloguj się").performClick()
        assertEquals(1, login)
    }

    @Test
    fun theBarButtonOnlyAsksAndTheDialogCanBeLeft() {
        var asked = 0
        var confirmed = 0
        var dismissed = 0
        val actions = DraftsActions(onAskDeleteAll = { asked++ }, onConfirmDeleteAll = { confirmed++ }, onDismissDeleteAll = { dismissed++ })
        show(loaded(*rows.toTypedArray()), actions)
        compose.onNodeWithText("Usuń wszystkie").performClick()
        assertEquals(listOf(1, 0, 0), listOf(asked, confirmed, dismissed), "the button of the bar asks, it never deletes")
    }

    @Test
    fun theDialogAsksForConfirmationAndCancelDeletesNothing() {
        var confirmed = 0
        var dismissed = 0
        show(loaded(*rows.toTypedArray(), confirm = true), DraftsActions(onConfirmDeleteAll = { confirmed++ }, onDismissDeleteAll = { dismissed++ }))
        compose.onNodeWithText("Usunąć wszystkie szkice?").assertExists()
        compose.onNodeWithText("Anuluj").performClick()
        assertEquals(listOf(0, 1), listOf(confirmed, dismissed))
    }

    @Test
    fun theConfirmationDeletes() {
        var confirmed = 0
        show(loaded(*rows.toTypedArray(), confirm = true), DraftsActions(onConfirmDeleteAll = { confirmed++ }))
        compose.onNode(hasText("Usuń wszystkie") and hasAnyAncestor(isDialog())).performClick()
        assertEquals(1, confirmed)
    }
}
