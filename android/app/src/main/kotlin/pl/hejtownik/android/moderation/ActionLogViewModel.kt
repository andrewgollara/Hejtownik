package pl.hejtownik.android.moderation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.moderation.ActionLog
import pl.hejtownik.core.moderation.ActionLogEntry

class ActionLogViewModel(private val log: ActionLog, viewer: ViewerStore) : ViewModel() {
    val entries: StateFlow<List<ActionLogEntry>> = combine(log.entries, viewer.moderatorLevel) { entries, level -> if (level.isModerator) entries else emptyList() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun refresh() {
        viewModelScope.launch { log.refresh() }
    }

    fun clear() {
        viewModelScope.launch { log.clear() }
    }
}
