package pl.hejtownik.android.stats

import pl.hejtownik.core.stats.AntiDopingCheck
import pl.hejtownik.core.stats.HejtoStatsRepository
import pl.hejtownik.core.stats.LatestAchievement
import pl.hejtownik.core.stats.RankingPage
import pl.hejtownik.core.stats.RankingRow
import pl.hejtownik.core.stats.StatCell
import pl.hejtownik.core.stats.StatFigure
import pl.hejtownik.core.stats.StatTrend
import pl.hejtownik.core.stats.StatsComparison
import pl.hejtownik.core.stats.StatsError
import pl.hejtownik.core.stats.StatsPeriod
import pl.hejtownik.core.stats.StatsPostEntry
import pl.hejtownik.core.stats.StatsResult
import pl.hejtownik.core.stats.UserStatsPage
import pl.hejtownik.core.stats.UserTagStats

internal sealed interface StatsCall {
    data class Ranking(val tag: String, val period: StatsPeriod, val comparison: StatsComparison) : StatsCall
    data class Check(val tag: String) : StatsCall
    data object Latest : StatsCall
    data class User(val name: String) : StatsCall
    data object Clear : StatsCall
}

internal class FakeStatsRepository : HejtoStatsRepository {
    val calls = mutableListOf<StatsCall>()
    var ranking: suspend (String, StatsPeriod, StatsComparison) -> StatsResult<RankingPage> = { tag, _, _ -> StatsResult.Ok(rankingPage(tag)) }
    var check: suspend (String) -> StatsResult<AntiDopingCheck> = { tag -> StatsResult.Ok(antiDoping(tag)) }
    var latest: suspend () -> StatsResult<List<LatestAchievement>> = { StatsResult.Ok(emptyList()) }
    var user: suspend (String) -> StatsResult<UserStatsPage> = { name -> StatsResult.Ok(userPage(name)) }

    override suspend fun ranking(tag: String, period: StatsPeriod, comparison: StatsComparison): StatsResult<RankingPage> {
        calls += StatsCall.Ranking(tag, period, comparison)
        return ranking.invoke(tag, period, comparison)
    }

    override suspend fun check(tag: String): StatsResult<AntiDopingCheck> {
        calls += StatsCall.Check(tag)
        return check.invoke(tag)
    }

    override suspend fun latestAchievements(): StatsResult<List<LatestAchievement>> {
        calls += StatsCall.Latest
        return latest.invoke()
    }

    override suspend fun user(name: String): StatsResult<UserStatsPage> {
        calls += StatsCall.User(name)
        return user.invoke(name)
    }

    override suspend fun posts(name: String): StatsResult<List<StatsPostEntry>> = error("the stats screens never ask for posts")

    override suspend fun clearCache() {
        calls += StatsCall.Clear
    }
}

internal fun cell(text: String, number: Double? = null, trend: StatTrend = StatTrend.Unknown, previous: String? = null) =
    StatCell(text = text, number = number ?: text.filter { it.isDigit() || it == ',' }.replace(',', '.').toDoubleOrNull(), trend = trend, previousText = previous)

internal fun row(rank: Int, user: String, total: String, trend: StatTrend = StatTrend.Unknown, trophy: String? = null) = RankingRow(
    rank = rank,
    trophy = trophy,
    user = user,

    avatarUrl = null,
    cells = listOf(cell(total, trend = trend, previous = "757 km w analogicznym okresie miesiąc wcześniej"), cell("12"), cell("20 km"), cell("45 km")),
)

internal fun rankingPage(tag: String, label: String? = "2026-12", rows: List<RankingRow> = listOf(row(1, "rider_one", "1 200 km", trophy = "gold"), row(2, "kasia", "900 km", StatTrend.Up), row(3, "ola", "400 km", StatTrend.Down))) = RankingPage(
    tag = tag,
    periodLabel = label,
    headers = listOf("Lp.", "Użytkownik", "Dystans", "Aktywności", "Średnia", "Najdłuższa"),
    rows = rows,
    weekStats = emptyList(),
    monthStats = emptyList(),
    menuTags = emptyList(),
    updatedAt = "2026-12-25 11:55",
)

internal fun antiDoping(tag: String, difference: String = "0") = AntiDopingCheck(
    tag = tag,
    countedLabel = "Zliczony łączny dystans",
    counted = cell("420 856 km"),
    lastPostLabel = "Dystans z ostatniego posta",
    lastPost = cell("420 856 km"),
    differenceLabel = "Różnica",
    difference = cell(difference),
)

internal fun userPage(name: String) = UserStatsPage(
    user = name,
    badge = "Lider",
    avatarUrl = null,
    tags = listOf(
        UserTagStats("rowerowyrownik", listOf(StatFigure("Całkowity dystans", cell("10 831 km")), StatFigure("Liczba aktywności", cell("298")), StatFigure("Średni dystans", cell("36 km")), StatFigure("Najdłuższa aktywność", cell("164 km")))),
        UserTagStats("nowywyzwaniaznikad", listOf(StatFigure("Razem", cell("5 szt.")))),
    ),
)

internal fun achievement(user: String, tag: String = "rowerowyrownik", name: String = "Walnij setkę!", level: Int? = 2) = LatestAchievement(
    user = user,
    avatarUrl = null,
    tag = tag,
    name = name,
    level = level,
    requirement = "100 km",
    imageName = null,
    postSlug = "slug-$user",
    equation = null,
    at = "2026-12-23T18:30:03",
)

internal val NotThere: StatsResult<Nothing> = StatsResult.Err(StatsError.NotFound)
