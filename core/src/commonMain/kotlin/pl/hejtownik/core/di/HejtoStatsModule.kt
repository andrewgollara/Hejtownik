package pl.hejtownik.core.di

import org.koin.core.module.Module
import org.koin.dsl.module
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.platform.defaultUserAgent
import pl.hejtownik.core.stats.HejtoStatsClient
import pl.hejtownik.core.stats.HejtoStatsRepository
import pl.hejtownik.core.stats.StatsLimitsStore

fun hejtoStatsModule(
    userAgent: String = defaultUserAgent(),
    limits: StatsLimitsStore,
    holdOff: suspend () -> Long? = { null },
    logger: CoreLogger = CoreLogger.None,
): Module = module {
    single<HejtoStatsRepository> { HejtoStatsClient(get(), userAgent, limits, holdOff, logger) }
}
