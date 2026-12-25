package pl.hejtownik.android.route

import pl.hejtownik.android.BuildConfig
import pl.hejtownik.core.route.RouteMode

object TorOffer {
    val offered: Boolean = BuildConfig.ROUTE_TOR && BuildConfig.TOR_MODULE_PUBLISHED
}

fun torEngineFor(offered: Boolean, build: () -> RouteEngine): RouteEngine = if (offered) build() else NotYetEngine(RouteMode.Tor)

fun torModuleManagerFor(offered: Boolean, build: () -> TorModuleManager): TorModuleManager = if (offered) build() else TorModuleManager.none()
