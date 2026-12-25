package pl.hejtownik.core.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.dsl.module
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.HejtoApi
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.api.createHejtoHttpClient
import pl.hejtownik.core.platform.createHttpClientEngine
import pl.hejtownik.core.platform.defaultUserAgent
import pl.hejtownik.core.route.RoutePolicy

fun coreModule(
    userAgent: String = defaultUserAgent(),
    logger: CoreLogger = CoreLogger.None,
    route: RoutePolicy = RoutePolicy.Off,
): Module = coreModuleOver(userAgent, logger) { createHttpClientEngine(route) }

internal fun coreModuleOver(
    userAgent: String,
    logger: CoreLogger,
    engine: () -> HttpClientEngine,
): Module = module {
    single<Json> { HejtoJson.default }
    single<HttpClient> { createHejtoHttpClient(engine()) }
    single<HejtoApi> {
        HejtoApi(
            client = get(),
            tokenSource = get(),
            userAgent = userAgent,
            json = get(),
            logger = logger,
        )
    }
}
