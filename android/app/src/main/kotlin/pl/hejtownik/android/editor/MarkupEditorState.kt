package pl.hejtownik.android.editor

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.then
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextRange
import pl.hejtownik.android.clock.uptimeMillis
import pl.hejtownik.core.markup.Completion
import pl.hejtownik.core.markup.CompletionKind
import pl.hejtownik.core.markup.EditHistory
import pl.hejtownik.core.markup.InlineMark
import pl.hejtownik.core.markup.MarkupEdit
import pl.hejtownik.core.markup.MarkupFormat
import pl.hejtownik.core.markup.MarkupLimits
import pl.hejtownik.core.markup.MarkupNotice
import pl.hejtownik.core.markup.MarkupSanitizer
import pl.hejtownik.core.markup.MarkupState
import pl.hejtownik.designsystem.component.FormatAction

data class LinkDialogRequest(val url: String, val label: String, val canRemove: Boolean)

@Stable
class MarkupEditorState(
    val textState: TextFieldState,
    private val nowMillis: () -> Long = ::uptimeMillis,
) {
    private var history = EditHistory(snapshot())

    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    var notice by mutableStateOf<MarkupNotice?>(null)
        private set

    var linkDialog by mutableStateOf<LinkDialogRequest?>(null)
        private set

    val inputTransformation: InputTransformation = InputTransformation {
        val cleaned = cleanInput(asCharSequence().toString(), selection.min)
        if (cleaned != null) {
            replace(0, length, cleaned.text)
            selection = TextRange(cleaned.caret)
            if (cleaned.truncated) pasteTruncated = true
        }
    }.then(TypingHelpers)

    var pasteTruncated by mutableStateOf(false)
        private set

    fun resetHistory() {
        history = EditHistory(snapshot())
        notice = null
        pasteTruncated = false
        refresh()
    }

    internal class Cleaned(val text: String, val caret: Int, val truncated: Boolean)

    private fun snapshot(): MarkupEdit {
        val sel = textState.selection
        return MarkupEdit(textState.text.toString(), sel.min, sel.max)
    }

    fun active(): Set<FormatAction> {
        val s = snapshot()
        val state: MarkupState = MarkupFormat.stateAt(s.text, s.start, s.end)
        return buildSet {
            if (state.bold) add(FormatAction.Bold)
            if (state.italic) add(FormatAction.Italic)
            if (state.strike) add(FormatAction.Strike)
            if (state.spoiler) add(FormatAction.Spoiler)
            if (state.code) add(FormatAction.Code)
            if (state.quote) add(FormatAction.Quote)
            if (state.bullets) add(FormatAction.Bullets)
            if (state.numbers) add(FormatAction.Numbers)
            if (state.codeBlock) add(FormatAction.CodeBlock)
            if (state.link) add(FormatAction.Link)
        }
    }

    fun onTextChanged() {
        val now = snapshot()
        if (now.text == history.current.text) return
        if (now.text.length < MarkupLimits.HARD_CAP) pasteTruncated = false
        history.commit(now, typing = true, nowMillis = nowMillis())
        notice = null
        refresh()
    }

    fun perform(action: FormatAction) {
        val s = snapshot()
        val edit = when (action) {
            FormatAction.Bold -> MarkupFormat.toggle(s.text, s.start, s.end, InlineMark.Bold)
            FormatAction.Italic -> MarkupFormat.toggle(s.text, s.start, s.end, InlineMark.Italic)
            FormatAction.Strike -> MarkupFormat.toggle(s.text, s.start, s.end, InlineMark.Strike)
            FormatAction.Spoiler -> MarkupFormat.toggle(s.text, s.start, s.end, InlineMark.Spoiler)
            FormatAction.Code -> MarkupFormat.toggle(s.text, s.start, s.end, InlineMark.Code)
            FormatAction.Quote -> MarkupFormat.toggleQuote(s.text, s.start, s.end)
            FormatAction.Bullets -> MarkupFormat.toggleBullets(s.text, s.start, s.end)
            FormatAction.Numbers -> MarkupFormat.toggleNumbers(s.text, s.start, s.end)
            FormatAction.CodeBlock -> MarkupFormat.toggleCodeBlock(s.text, s.start, s.end)
            FormatAction.Link -> {
                val span = MarkupFormat.linkAt(s.text, s.start, s.end)
                linkDialog = LinkDialogRequest(
                    url = span?.url.orEmpty(),
                    label = span?.label ?: s.text.substring(s.start, s.end).lineSequence().firstOrNull().orEmpty(),
                    canRemove = span != null,
                )
                return
            }
        }
        notice = edit.notice
        if (edit.changed && edit.text.length <= MarkupLimits.HARD_CAP) commit(edit)
    }

    fun confirmLink(url: String, label: String): Boolean {
        val s = snapshot()
        val edit = MarkupFormat.insertLink(s.text, s.start, s.end, url, label) ?: return false
        linkDialog = null
        notice = null
        commit(edit)
        return true
    }

    fun removeLink() {
        val s = snapshot()
        linkDialog = null
        val edit = MarkupFormat.unlink(s.text, s.start, s.end)
        if (edit.changed) commit(edit)
    }

    fun dismissLink() {
        linkDialog = null
    }

    fun complete(kind: CompletionKind, value: String): Boolean {
        val s = snapshot()
        if (s.start != s.end) return false
        val word = Completion.at(s.text, s.start)?.takeIf { it.kind == kind } ?: return false
        val edit = Completion.apply(s.text, word, value)
        if (!edit.changed || edit.text.length > MarkupLimits.HARD_CAP) return false
        notice = null
        commit(edit)
        return true
    }

    fun undo() = history.undo()?.let { restore(it) }

    fun redo() = history.redo()?.let { restore(it) }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (!(event.isCtrlPressed || event.isMetaPressed)) return false
        val shift = event.isShiftPressed
        val action: FormatAction? = when {
            event.key == Key.B && !shift -> FormatAction.Bold
            event.key == Key.I && !shift -> FormatAction.Italic
            event.key == Key.X && shift -> FormatAction.Spoiler
            event.key == Key.Eight && shift -> FormatAction.Bullets
            event.key == Key.Seven && shift -> FormatAction.Numbers
            event.key == Key.C && event.isAltPressed -> FormatAction.CodeBlock
            event.key == Key.K && !shift -> FormatAction.Link
            else -> null
        }
        if (action != null) {
            perform(action)
            return true
        }
        return when {
            event.key == Key.Z && !shift -> { undo(); true }
            event.key == Key.Z && shift -> { redo(); true }
            event.key == Key.Y && !shift -> { redo(); true }
            else -> false
        }
    }

    private fun commit(edit: MarkupEdit) {
        write(edit)
        history.commit(snapshot())
        refresh()
    }

    private fun restore(edit: MarkupEdit) {
        write(edit)
        notice = null
        refresh()
    }

    private fun refresh() {
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    private fun write(edit: MarkupEdit) {
        textState.edit {
            replaceChangedPart(edit.text)
            selection = TextRange(edit.start.coerceIn(0, length), edit.end.coerceIn(0, length))
        }
    }

    companion object {

        @OptIn(ExperimentalFoundationApi::class)
        internal val TypingHelpers: InputTransformation = InputTransformation {
            if (changes.changeCount != 1) return@InputTransformation
            val now = changes.getRange(0)
            val before = changes.getOriginalRange(0)
            val text = asCharSequence().toString()
            val edit = when {
                before.length == 0 && now.length == 1 && text[now.start] == '\n' && selection.collapsed && selection.start == now.end ->
                    MarkupFormat.continueList(text, now.end)
                before.length > 0 && now.length > 0 ->
                    MarkupFormat.linkOnPaste(originalText.toString(), before.min, before.max, text.substring(now.start, now.end))
                else -> null
            }
            if (edit != null && edit.text.length <= MarkupLimits.HARD_CAP) {
                replaceChangedPart(edit.text)
                selection = TextRange(edit.start, edit.end)
            }
        }

        internal fun cleanInput(raw: String, caretAt: Int): Cleaned? {
            if (!MarkupSanitizer.needsCleaning(raw)) return null
            val caret = caretAt.coerceIn(0, raw.length)
            val clean = MarkupSanitizer.clamp(raw)
            val newCaret = MarkupSanitizer.clamp(raw.substring(0, caret)).length.coerceAtMost(clean.length)
            return Cleaned(clean, newCaret, truncated = raw.length > MarkupLimits.HARD_CAP)
        }
    }
}

internal fun TextFieldBuffer.replaceChangedPart(new: String) {
    val old = asCharSequence().toString()
    var p = 0
    while (p < old.length && p < new.length && old[p] == new[p]) p++
    if (p > 0 && p < old.length && old[p - 1].isHighSurrogate()) p--
    var q = 0
    while (q < old.length - p && q < new.length - p && old[old.length - 1 - q] == new[new.length - 1 - q]) q++
    if (q > 0 && new[new.length - q].isLowSurrogate()) q--
    replace(p, old.length - q, new.substring(p, new.length - q))
}
