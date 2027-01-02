package pl.hejtownik.android.mute

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

interface MuteListStore {
    val entries: StateFlow<List<String>>

    val rules: StateFlow<MuteRules>

    val hidden: StateFlow<List<String>>

    fun add(raw: String): MuteAdd

    fun remove(entry: String)

    fun clear()

    fun hide(slug: String)

    fun unhide(slug: String)

    fun clearHidden()
}

open class MemoryMuteList(initial: List<String> = emptyList(), initialHidden: List<String> = emptyList()) : MuteListStore {
    private val lock = Any()
    private val listState = MutableStateFlow(initial)
    private val rulesState = MutableStateFlow(MuteRules.of(initial))
    private val hiddenState = MutableStateFlow(initialHidden)

    final override val entries: StateFlow<List<String>> = listState.asStateFlow()
    final override val rules: StateFlow<MuteRules> = rulesState.asStateFlow()
    final override val hidden: StateFlow<List<String>> = hiddenState.asStateFlow()

    final override fun add(raw: String): MuteAdd = synchronized(lock) {
        val result = MuteEntries.add(listState.value, raw)
        if (result is MuteAdd.Added) publishEntries(listState.value + result.entry)
        result
    }

    final override fun remove(entry: String) = synchronized(lock) {
        val key = fold(entry)
        val kept = listState.value.filterNot { fold(it) == key }
        if (kept.size != listState.value.size) publishEntries(kept)
    }

    final override fun clear() = synchronized(lock) {
        if (listState.value.isNotEmpty()) publishEntries(emptyList())
    }

    final override fun hide(slug: String) = synchronized(lock) {
        val grown = HiddenPosts.add(hiddenState.value, slug)
        if (grown !== hiddenState.value) publishHidden(grown)
    }

    final override fun unhide(slug: String) = synchronized(lock) {
        val kept = hiddenState.value.filterNot { it == slug }
        if (kept.size != hiddenState.value.size) publishHidden(kept)
    }

    final override fun clearHidden() = synchronized(lock) {
        if (hiddenState.value.isNotEmpty()) publishHidden(emptyList())
    }

    protected open fun changed(entries: List<String>, hidden: List<String>) {}

    private fun publishEntries(list: List<String>) {
        listState.value = list
        rulesState.value = MuteRules.of(list)
        changed(list, hiddenState.value)
    }

    private fun publishHidden(list: List<String>) {
        hiddenState.value = list
        changed(listState.value, list)
    }
}
