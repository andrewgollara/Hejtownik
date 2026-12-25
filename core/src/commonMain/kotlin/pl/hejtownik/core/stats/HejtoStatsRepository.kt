package pl.hejtownik.core.stats

interface HejtoStatsRepository {
    suspend fun ranking(
        tag: String,
        period: StatsPeriod = StatsPeriod.CurrentMonth,
        comparison: StatsComparison = StatsComparison.PreviousPeriod,
    ): StatsResult<RankingPage>

    suspend fun check(tag: String): StatsResult<AntiDopingCheck>

    suspend fun latestAchievements(): StatsResult<List<LatestAchievement>>

    suspend fun user(name: String): StatsResult<UserStatsPage>

    suspend fun posts(name: String): StatsResult<List<StatsPostEntry>>

    suspend fun clearCache()
}
