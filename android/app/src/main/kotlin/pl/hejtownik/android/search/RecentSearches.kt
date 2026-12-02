package pl.hejtownik.android.search

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object RecentSearches {
    const val MAX = 10
    const val MAX_LENGTH = 100

    fun normalize(raw: String): String? =
        raw.trim().replace(Regex("\\s+"), " ").take(MAX_LENGTH).trim().takeIf { it.isNotEmpty() }

    fun remember(list: List<String>, query: String): List<String> {
        val entry = normalize(query) ?: return list
        return (listOf(entry) + list.filterNot { it.equals(entry, ignoreCase = true) }).take(MAX)
    }

    fun forget(list: List<String>, query: String): List<String> = list.filterNot { it.equals(query.trim(), ignoreCase = true) }

    fun encode(list: List<String>): String = list.joinToString("\n")

    fun decode(stored: String?): List<String> =
        stored.orEmpty().lineSequence().mapNotNull(::normalize).distinctBy { it.lowercase() }.take(MAX).toList()
}

interface SearchHistoryStore {
    val recent: StateFlow<List<String>>

    fun remember(query: String)

    fun forget(query: String)

    fun clear()
}

class MemorySearchHistory(initial: List<String> = emptyList()) : SearchHistoryStore {
    private val state = MutableStateFlow(initial)
    override val recent: StateFlow<List<String>> = state.asStateFlow()
    override fun remember(query: String) = state.update { RecentSearches.remember(it, query) }
    override fun forget(query: String) = state.update { RecentSearches.forget(it, query) }
    override fun clear() = state.update { emptyList() }
}
