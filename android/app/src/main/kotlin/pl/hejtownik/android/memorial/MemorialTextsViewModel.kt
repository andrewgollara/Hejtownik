package pl.hejtownik.android.memorial

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.android.settings.LocalSettingsStore

data class MemorialTextsUi(
    val texts: List<String>,
    val isDefault: Boolean,
    val refusal: MemorialRefusal? = null,
) {
    val full: Boolean get() = texts.size >= MEMORIAL_MAX_TEXTS
}

class MemorialTextsViewModel(private val local: LocalSettingsStore) : ViewModel() {

    private val _state = MutableStateFlow(uiOf(refusal = null))
    val state: StateFlow<MemorialTextsUi> = _state.asStateFlow()

    init {
        viewModelScope.launch { local.settings.collect { _state.update { ui -> uiOf(ui.refusal) } } }
    }

    private fun uiOf(refusal: MemorialRefusal?): MemorialTextsUi {
        val elite = local.settings.value.elite
        return MemorialTextsUi(texts = elite.texts, isDefault = elite.memorialTexts == null, refusal = refusal)
    }

    fun add(raw: String): Boolean = apply { it.withAdded(raw) }

    fun edit(index: Int, raw: String): Boolean = apply { it.withEdited(index, raw) }

    fun delete(index: Int) {
        apply { MemorialEdit.Done(it.withoutIndex(index)) }
    }

    fun reset() {
        local.update { it.copy(elite = it.elite.copy(memorialTexts = null)) }
        _state.update { uiOf(refusal = null) }
    }

    fun dismissRefusal() = _state.update { it.copy(refusal = null) }

    private fun apply(edit: (List<String>) -> MemorialEdit): Boolean {
        val current = local.settings.value.elite.texts
        return when (val result = edit(current)) {
            is MemorialEdit.Done -> {
                if (result.texts != current) local.update { it.copy(elite = it.elite.copy(memorialTexts = result.texts)) }
                _state.update { uiOf(refusal = null) }
                true
            }
            is MemorialEdit.Refused -> {
                _state.update { it.copy(refusal = result.reason) }
                false
            }
        }
    }
}
