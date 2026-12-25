package pl.hejtownik.core.stats

enum class StatTrend { Up, Down, Flat, Unknown }

data class StatCell(
    val text: String,
    val number: Double? = null,
    val numbers: List<Double> = emptyList(),
    val unit: String? = null,
    val previousText: String? = null,
    val previousNumber: Double? = null,
    val trend: StatTrend = StatTrend.Unknown,
    val icon: String? = null,
)

data class Equation(val start: Double, val terms: List<Double>, val end: Double)

data class WeekStat(val week: Int, val year: Int, val weekNumber: Int, val total: Double?, val activities: Int?)

data class MonthStat(val month: Int, val name: String, val total: Double?, val activities: Int?)

data class RankingRow(
    val rank: Int?,
    val trophy: String?,
    val user: String,
    val avatarUrl: String?,
    val cells: List<StatCell>,
) {
    val total: StatCell? get() = cells.getOrNull(0)
    val count: StatCell? get() = cells.getOrNull(1)
    val average: StatCell? get() = cells.getOrNull(2)
    val longest: StatCell? get() = cells.getOrNull(3)
}

data class RankingPage(
    val tag: String,
    val periodLabel: String?,
    val headers: List<String>,
    val rows: List<RankingRow>,
    val weekStats: List<WeekStat>,
    val monthStats: List<MonthStat>,
    val menuTags: List<String>,
    val updatedAt: String?,
)

data class StatFigure(val label: String, val cell: StatCell)

data class UserTagStats(val tag: String, val figures: List<StatFigure>) {
    val total: StatCell? get() = figures.getOrNull(0)?.cell
    val count: StatCell? get() = figures.getOrNull(1)?.cell
    val average: StatCell? get() = figures.getOrNull(2)?.cell
    val longest: StatCell? get() = figures.getOrNull(3)?.cell
}

data class UserStatsPage(val user: String, val badge: String?, val avatarUrl: String?, val tags: List<UserTagStats>)

data class LatestAchievement(
    val user: String,
    val avatarUrl: String?,
    val tag: String,
    val name: String,
    val level: Int?,
    val requirement: String?,
    val imageName: String?,
    val postSlug: String?,
    val equation: Equation?,
    val at: String?,
)

data class AntiDopingCheck(
    val tag: String,
    val countedLabel: String,
    val counted: StatCell,
    val lastPostLabel: String,
    val lastPost: StatCell,
    val differenceLabel: String,
    val difference: StatCell,
) {
    val balanced: Boolean? get() = difference.number?.let { it == 0.0 }
}

data class StatsPostEntry(
    val at: String?,
    val tag: String?,
    val delta: StatCell?,
    val equation: Equation?,
    val postSlug: String?,
)

sealed interface StatsPeriod {
    data object CurrentMonth : StatsPeriod
    data class Month(val year: Int, val month: Int) : StatsPeriod
    data object CurrentYear : StatsPeriod
    data class Year(val year: Int) : StatsPeriod
}

enum class StatsComparison { PreviousPeriod, SameMonthLastYear }
