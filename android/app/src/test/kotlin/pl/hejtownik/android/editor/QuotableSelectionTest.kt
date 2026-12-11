package pl.hejtownik.android.editor

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuData
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.material3.Text
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.HejtoQuotableSelection
import pl.hejtownik.designsystem.component.QUOTE_ITEM_KEY
import pl.hejtownik.designsystem.component.QuoteSelectionBridge
import pl.hejtownik.designsystem.component.SELECTION_CLIP_LABEL
import pl.hejtownik.designsystem.component.quoteMenuItem
import pl.hejtownik.designsystem.component.copiedSelectionText
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class QuotableSelectionTest {
    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose: ComposeContentTestRule get() = rules.compose

    private val clipboard: ClipboardManager
        get() = ApplicationProvider.getApplicationContext<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private fun clipText(): String? = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()

    private class Session : TextContextMenuSession {
        var closed = 0
        override fun close() {
            closed++
        }
    }

    private fun copyItem(onClick: (TextContextMenuSession) -> Unit) = TextContextMenuItem(TextContextMenuKeys.CopyKey, "Copy", 0, onClick)

    @Test
    fun theCopiedTextIsReturned() = runTest {
        val text = copiedSelectionText(clipboard) { clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "ala ma kota")) }
        assertEquals("ala ma kota", text)
    }

    @Test
    fun theSameTextAsBeforeIsStillTakenAsACopy() = runTest {
        clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "ala"))
        val text = copiedSelectionText(clipboard) { clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "ala")) }
        assertEquals("ala", text)
    }

    @Test
    fun noCopyGivesNullAndLeavesNoMarkerOnTheClipboard() = runTest {
        clipboard.setPrimaryClip(ClipData.newPlainText("", "stare"))
        assertNull(copiedSelectionText(clipboard) { })
        assertTrue(clipText() == null || clipText() == "", "the marker text is not left behind: ${clipText()}")
    }

    @Test
    fun aClipOfAnotherAppWrittenDuringTheWaitIsNotTakenAndNotTouched() = runTest {
        val text = copiedSelectionText(clipboard) { clipboard.setPrimaryClip(ClipData.newPlainText("haslo", "cudze")) }
        assertNull(text)
        assertEquals("cudze", clipText())
    }

    @Test
    fun aCopyWithAnotherLabelThanTheSelectionsIsNotTaken() = runTest {
        assertNull(copiedSelectionText(clipboard) { clipboard.setPrimaryClip(ClipData.newPlainText("", "cos")) })
        assertEquals("cos", clipText())
    }

    @Test
    fun chosenQuoteRunsTheMenusCopyItemAndPassesTheTextOn() = runTest {
        var quoted: String? = null
        val bridge = QuoteSelectionBridge(clipboard, this) { quoted = it }
        val session = Session()
        bridge.see(copyItem { clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "ala ma kota")) })
        bridge.quote(session)
        advanceUntilIdle()
        assertEquals("ala ma kota", quoted)
        assertEquals(1, session.closed)
    }

    @Test
    fun theCopyItemMayAnswerOnALaterFrame() = runTest {
        var quoted: String? = null
        val bridge = QuoteSelectionBridge(clipboard, this) { quoted = it }
        val later = { clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "pozniej")) }
        var asked = false
        bridge.see(copyItem { asked = true })
        bridge.quote(Session())
        assertTrue(asked, "the copy is requested inside the click")
        later()
        advanceUntilIdle()
        assertEquals("pozniej", quoted)
    }

    @Test
    fun otherItemsOfTheMenuAreNotMistakenForTheCopyItem() = runTest {
        var quoted: String? = null
        var ran = false
        val bridge = QuoteSelectionBridge(clipboard, this) { quoted = it }
        bridge.see(TextContextMenuItem(TextContextMenuKeys.SelectAllKey, "Select all", 0) { ran = true })
        val session = Session()
        bridge.quote(session)
        advanceUntilIdle()
        assertNull(quoted)
        assertTrue(!ran)
        assertEquals(1, session.closed)
    }

    @Test
    fun aSelectionThatCopiesNothingQuotesNothingAndSaysSo() = runTest {
        var quoted: String? = null
        var failures = 0
        val bridge = QuoteSelectionBridge(clipboard, this, onFailure = { failures++ }) { quoted = it }
        bridge.see(copyItem { })
        bridge.quote(Session())
        advanceUntilIdle()
        assertNull(quoted)
        assertEquals(1, failures)
    }

    @Test
    fun aMenuWithoutACopyItemSaysSoAndLeavesTheClipboardAlone() = runTest {
        clipboard.setPrimaryClip(ClipData.newPlainText("x", "moje"))
        var failures = 0
        val bridge = QuoteSelectionBridge(clipboard, this, onFailure = { failures++ }) { }
        bridge.quote(Session())
        advanceUntilIdle()
        assertEquals(1, failures)
        assertEquals("moje", clipText())
    }

    @Test
    fun aSuccessfulQuoteReportsNoFailure() = runTest {
        var failures = 0
        val bridge = QuoteSelectionBridge(clipboard, this, onFailure = { failures++ }) { }
        bridge.see(copyItem { clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "ok")) })
        bridge.quote(Session())
        advanceUntilIdle()
        assertEquals(0, failures)
    }

    private fun menuOf(build: TextContextMenuBuilderScope.() -> Unit): TextContextMenuData {
        val scope = TextContextMenuBuilderScope::class.java.getDeclaredConstructor().newInstance().apply(build)
        val method = TextContextMenuBuilderScope::class.java.methods.first { it.name.startsWith("build") && it.parameterCount == 0 }
        return method.invoke(scope) as TextContextMenuData
    }

    @Test
    fun theMenuGetsOneCytujItemThatQuotes() = runTest {
        var quoted: String? = null
        val bridge = QuoteSelectionBridge(clipboard, this) { quoted = it }
        bridge.see(copyItem { clipboard.setPrimaryClip(ClipData.newPlainText(SELECTION_CLIP_LABEL, "kota")) })
        val items = menuOf { quoteMenuItem("Cytuj", bridge) }.components.filterIsInstance<TextContextMenuItem>()
        val item = items.single()
        assertEquals("Cytuj", item.label)
        assertEquals(QUOTE_ITEM_KEY, item.key)
        item.onClick(Session())
        advanceUntilIdle()
        assertEquals("kota", quoted)
    }

    private fun host(onQuote: ((String) -> Unit)?, whole: String? = null) {
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                HejtoQuotableSelection(onQuote = onQuote, wholeMarkdown = whole) { Text("ala ma kota", Modifier.testTag("body")) }
            }
        }
        compose.waitForIdle()
    }

    private val quoteActions
        get() = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.config[SemanticsActions.CustomActions] }.filter { it.label == "Cytuj" }

    @Test
    fun theTextIsShownWhenItCannotBeQuoted() {
        host(onQuote = null, whole = "ala ma kota")
        compose.onNodeWithTag("body").assertExists()
        assertTrue(quoteActions.isEmpty(), "no quote action without a quote target")
    }

    @Test
    fun theTextIsShownWhenItCanBeQuoted() {
        host(onQuote = {})
        compose.onNodeWithTag("body").assertExists()
        assertTrue(quoteActions.isEmpty(), "a body without its whole text offers the selection only")
    }

    @Test
    fun aScreenReaderCanQuoteTheWholeText() {
        var quoted: String? = null
        host(onQuote = { quoted = it }, whole = "ala **ma** [kota](https://example.com)")
        val action = quoteActions.single()
        compose.runOnUiThread { action.action() }
        assertEquals("ala ma kota", quoted)
    }
}
