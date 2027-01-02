package pl.hejtownik.android.mute

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MuteNotice { TooShort, TooLong, Invalid, Duplicate, ListFull }

fun MuteAdd.toNotice(): MuteNotice? = when (this) {
    is MuteAdd.Added -> null
    MuteAdd.Invalid -> MuteNotice.Invalid
    MuteAdd.TooShort -> MuteNotice.TooShort
    MuteAdd.TooLong -> MuteNotice.TooLong
    MuteAdd.Duplicate -> MuteNotice.Duplicate
    MuteAdd.ListFull -> MuteNotice.ListFull
}

data class MuteSettingsState(
    val entries: List<String> = emptyList(),
    val hidden: List<String> = emptyList(),
    val notice: MuteNotice? = null,
)

class MuteSettingsViewModel(private val store: MuteListStore) : ViewModel() {

    private val _state = MutableStateFlow(MuteSettingsState(entries = store.entries.value, hidden = store.hidden.value))
    val state: StateFlow<MuteSettingsState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            store.entries.collect { entries -> _state.update { it.copy(entries = entries) } }
        }
        viewModelScope.launch {
            store.hidden.collect { hidden -> _state.update { it.copy(hidden = hidden) } }
        }
    }

    fun add(raw: String): Boolean {
        val notice = store.add(raw).toNotice()
        _state.update { it.copy(notice = notice) }
        return notice == null
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    fun remove(entry: String) = store.remove(entry)

    fun unhide(slug: String) = store.unhide(slug)

    fun clearHidden() = store.clearHidden()

    fun clear() {
        store.clear()
        dismissNotice()
    }
}
