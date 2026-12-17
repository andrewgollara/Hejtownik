package pl.hejtownik.android.tinder

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.core.repo.CachedViewer
import pl.hejtownik.core.words.DisplayText
import pl.hejtownik.core.words.WordProfile

@Immutable
data class MyWord(val stem: String, val text: String) {
    override fun toString(): String = "MyWord"
}

@Immutable
data class TinderMyWordsState(val words: List<MyWord> = emptyList(), val loaded: Boolean = false) {
    override fun toString(): String = "TinderMyWordsState(words=${words.size})"
}

class TinderMyWordsViewModel(
    private val cache: WordCacheStore,
    private val store: TinderStore,
    private val now: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

    private val _state = MutableStateFlow(TinderMyWordsState())
    val state: StateFlow<TinderMyWordsState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val viewer = cache.load(now()).viewer
            val excluded = store.state.value.excludedWords.toSet()
            _state.value = TinderMyWordsState(topWords(viewer?.profile, excluded), loaded = true)
        }
    }

    fun exclude(stem: String) {
        _state.update { s -> s.copy(words = s.words.filterNot { it.stem == stem }) }
        viewModelScope.launch {
            store.commit { it.withExcludedWord(stem) }
            val viewer = cache.load(now()).viewer ?: return@launch
            if (stem !in viewer.profile.stems) return@launch
            val kept = viewer.profile.stems - stem
            cache.saveViewer(CachedViewer(WordProfile(kept, viewer.profile.tokenTotal, viewer.profile.docCount), viewer.builtAtMillis, viewer.coldStart, viewer.topTags, viewer.communities))
            refresh()
        }
    }

    companion object {
        const val SHOWN = 12

        internal fun topWords(profile: WordProfile?, excluded: Set<String>): List<MyWord> = profile?.stems.orEmpty().entries
            .filter { it.key !in excluded }
            .sortedWith(compareByDescending<Map.Entry<String, pl.hejtownik.core.words.StemCount>> { it.value.count }.thenBy { it.key })
            .take(SHOWN)
            .map { MyWord(it.key, DisplayText.sanitize(it.value.surface, DisplayText.CHIP_MAX)) }
            .filter { it.text.isNotEmpty() }
    }
}
