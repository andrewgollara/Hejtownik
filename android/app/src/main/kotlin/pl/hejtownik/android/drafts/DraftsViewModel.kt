package pl.hejtownik.android.drafts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.editor.DraftPersistence
import pl.hejtownik.android.editor.DraftRow
import pl.hejtownik.android.editor.PostDrafts
import pl.hejtownik.android.editor.postDraftKey
import pl.hejtownik.android.editor.postDraftSlot
import pl.hejtownik.android.editor.StoredDraft
import pl.hejtownik.android.editor.draftRows
import pl.hejtownik.android.interact.SnackbarAction
import pl.hejtownik.android.interact.SnackbarActionLabel
import pl.hejtownik.android.interact.SnackbarController
import pl.hejtownik.android.interact.SnackbarMessage
import pl.hejtownik.android.interact.SnackbarText
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

data class DraftsUiState(
    val loggedIn: Boolean,
    val rows: List<DraftRow> = emptyList(),
    val now: Long = 0L,
    val confirmDeleteAll: Boolean = false,
)

class DraftsViewModel(
    private val persistence: DraftPersistence,
    private val sessionManager: SessionManager,
    private val messages: SnackbarController,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(DraftsUiState(loggedIn = sessionManager.state.value is SessionState.LoggedIn))
    val state: StateFlow<DraftsUiState> = _state.asStateFlow()

    private var stored: List<StoredDraft> = emptyList()

    init {
        refresh()
        viewModelScope.launch {
            sessionManager.state.map { it is SessionState.LoggedIn }.distinctUntilChanged().collect { loggedIn ->
                _state.update { it.copy(loggedIn = loggedIn) }
                refresh()
            }
        }
    }

    fun refresh() {
        val loggedIn = _state.value.loggedIn
        if (loggedIn) PostDrafts(persistence).migrate()
        stored = if (loggedIn) persistence.entries() else emptyList()
        _state.update { it.copy(rows = draftRows(stored), now = clock(), confirmDeleteAll = it.confirmDeleteAll && stored.isNotEmpty()) }
    }

    fun delete(id: String) {
        val row = _state.value.rows.firstOrNull { it.id == id } ?: return
        val removed = stored.filter { it.key in row.keys }
        val owner = currentUsername()
        row.keys.forEach(persistence::clear)
        refresh()
        messages.show(SnackbarMessage(SnackbarText.DraftDeleted(row.id), SnackbarAction(SnackbarActionLabel.Undo) { undo(removed, owner) }))
    }

    fun askDeleteAll() {
        if (_state.value.rows.isNotEmpty()) _state.update { it.copy(confirmDeleteAll = true) }
    }

    fun dismissDeleteAll() = _state.update { it.copy(confirmDeleteAll = false) }

    fun confirmDeleteAll() {
        _state.value.rows.flatMap { it.keys }.forEach(persistence::clear)
        _state.update { it.copy(confirmDeleteAll = false) }
        refresh()
    }

    private fun currentUsername(): String? = (sessionManager.state.value as? SessionState.LoggedIn)?.username

    private fun undo(removed: List<StoredDraft>, owner: String?) {
        if (owner == null || currentUsername() != owner) return
        val posts = PostDrafts(persistence)
        val (slotted, others) = removed.partition { postDraftSlot(it.key) != null }
        for (draft in others) if (persistence.load(draft.key) == null) persistence.restore(draft.key, draft.text, draft.writtenAt)
        for ((slot, parts) in slotted.groupBy { postDraftSlot(it.key).orEmpty() }) {
            val taken = posts.isTaken(slot)
            val into = if (taken) posts.freeId() ?: continue else slot
            for (draft in parts) persistence.restore(draft.key.replaceFirst(postDraftKey(slot), postDraftKey(into)), draft.text, draft.writtenAt)
        }
        refresh()
    }
}
