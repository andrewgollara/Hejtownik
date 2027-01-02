package pl.hejtownik.core.di

import io.ktor.client.HttpClient
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import pl.hejtownik.core.CoreLogger
import pl.hejtownik.core.api.TokenSource
import pl.hejtownik.core.auth.FallbackLoginStrategy
import pl.hejtownik.core.auth.HejtoWebLogin
import pl.hejtownik.core.auth.WebLoginDriver
import pl.hejtownik.core.auth.WebViewLoginStrategy
import pl.hejtownik.core.auth.LoginStrategy
import pl.hejtownik.core.auth.SecretStore
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionStore
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy

fun authModule(
    secretStore: SecretStore,
    userAgent: String,
    logger: CoreLogger = CoreLogger.None,
    route: RoutePolicy = RoutePolicy.Off,
): Module = module {
    single<SecretStore> { secretStore }
    single<SessionStore> { SessionStore(get()) }
    single { HejtoWebLogin(client = get<HttpClient>(), userAgent = userAgent, logger = logger) }

    single<LoginStrategy> {
        val web = get<HejtoWebLogin>()
        val driver = getOrNull<WebLoginDriver>()
        if (driver == null) web else FallbackLoginStrategy(web, WebViewLoginStrategy(driver, web, logger = logger), logger, routed = { route.mode != RouteMode.Off })
    }
    single<SessionManager> { SessionManager(loginStrategy = get(), store = get(), logger = logger, routed = { route.mode != RouteMode.Off }, routeEpoch = { route.epoch.value }) } bind TokenSource::class
}
