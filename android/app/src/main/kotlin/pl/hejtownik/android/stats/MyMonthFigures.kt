package pl.hejtownik.android.stats

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.core.stats.ChallengeCatalogue
import pl.hejtownik.core.stats.StatCell

data class MonthFigure(val year: Int, val month: Int, val cell: StatCell)

class MyMonthFigures {
    private val flow = MutableStateFlow<Map<String, MonthFigure>>(emptyMap())
    val figures: StateFlow<Map<String, MonthFigure>> = flow.asStateFlow()

    fun remember(tag: String, periodLabel: String?, cell: StatCell) {
        val (year, month) = parseMonth(periodLabel) ?: return
        flow.update { it + (key(tag) to MonthFigure(year, month, cell)) }
    }

    fun of(tag: String, year: Int, month: Int): StatCell? = flow.value[key(tag)]?.takeIf { it.year == year && it.month == month }?.cell

    fun clear() {
        flow.value = emptyMap()
    }

    private fun key(tag: String): String = ChallengeCatalogue.byTag(tag)?.tag ?: tag.trim().removePrefix("#").lowercase()

    private fun parseMonth(label: String?): Pair<Int, Int>? {
        val parts = label?.trim()?.split('-') ?: return null
        if (parts.size != 2) return null
        val year = parts[0].toIntOrNull() ?: return null
        val month = parts[1].toIntOrNull() ?: return null
        return if (year in 2000..2100 && month in 1..12) year to month else null
    }
}
