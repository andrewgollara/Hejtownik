package pl.hejtownik.android.route

import pl.hejtownik.core.route.RouteMode

val RouteMode.viaProxy: Boolean get() = this == RouteMode.Tor || this == RouteMode.Proxy
