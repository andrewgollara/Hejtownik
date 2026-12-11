package pl.hejtownik.designsystem.component

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.contextmenu.builder.TextContextMenuBuilderScope
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuComponent
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuSession
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.text.quotableText

@Composable
fun HejtoQuotableSelection(onQuote: ((String) -> Unit)?, wholeMarkdown: String? = null, content: @Composable () -> Unit) {
    if (onQuote == null) {
        content()
        return
    }
    val latestQuote = rememberUpdatedState(onQuote)
    val clipboard = LocalClipboard.current.nativeClipboard
    val scope = rememberCoroutineScope()
    val label = stringResource(R.string.ds_selection_quote)
    val context = LocalContext.current
    val failed = stringResource(R.string.ds_selection_quote_failed)
    val spoilerLabel = stringResource(R.string.ds_format_spoiler)
    val wholeText = remember(wholeMarkdown, spoilerLabel) { wholeMarkdown?.let { quotableText(it, spoilerLabel) } }
    val bridge = remember(clipboard, scope, failed) {
        QuoteSelectionBridge(clipboard, scope, onFailure = { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }) { latestQuote.value(it) }
    }
    Box(
        Modifier
            .then(
                if (wholeText.isNullOrBlank()) Modifier
                else Modifier.semantics { customActions = listOf(CustomAccessibilityAction(label) { latestQuote.value(wholeText); true }) },
            )
            .filterTextContextMenuComponents { component -> bridge.see(component); true }
            .appendTextContextMenuComponents { quoteMenuItem(label, bridge) },
    ) {
        SelectionContainer { content() }
    }
}

fun TextContextMenuBuilderScope.quoteMenuItem(label: String, bridge: QuoteSelectionBridge) {
    item(key = QUOTE_ITEM_KEY, label = label) { bridge.quote(this) }
}

const val QUOTE_ITEM_KEY: String = "hejto-quote"

class QuoteSelectionBridge(
    private val clipboard: ClipboardManager,
    private val scope: CoroutineScope,
    private val onFailure: () -> Unit = {},
    private val onQuote: (String) -> Unit,
) {
    private var copyItem: TextContextMenuItem? = null

    fun see(component: TextContextMenuComponent) {
        if (component.key == TextContextMenuKeys.CopyKey && component is TextContextMenuItem) copyItem = component
    }

    fun quote(session: TextContextMenuSession) {
        val copy = copyItem
        if (copy == null) {
            session.close()
            onFailure()
            return
        }

        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val text = copiedSelectionText(clipboard) { copy.onClick(session) }
            if (text == null) onFailure() else onQuote(text)
        }
        session.close()
    }
}

const val SELECTION_CLIP_LABEL: String = "plain text"

suspend fun copiedSelectionText(clipboard: ClipboardManager, requestCopy: () -> Unit): String? {
    val marker = ClipData.newPlainText(MarkerLabel, CopyMarker)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        marker.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }
    clipboard.setPrimaryClip(marker)
    requestCopy()
    repeat(CopyPolls) {
        val clip = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
        val text = clip?.getItemAt(0)?.text?.toString()
        val label = clip?.description?.label?.toString()
        when {
            label == MarkerLabel && text == CopyMarker -> Unit
            label == SELECTION_CLIP_LABEL && text != null -> return text
            clip != null -> return null
        }
        delay(CopyPollMillis)
    }
    val left = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
    if (left?.description?.label?.toString() == MarkerLabel && left.getItemAt(0)?.text?.toString() == CopyMarker) clipboard.clearPrimaryClip()
    return null
}

private const val MarkerLabel = "hejtownik-quote"
private const val CopyMarker = "\u0000hejtownik-quote\u0000"
private const val CopyPolls = 12
private const val CopyPollMillis = 25L
