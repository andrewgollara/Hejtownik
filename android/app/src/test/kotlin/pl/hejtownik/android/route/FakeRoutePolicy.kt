package pl.hejtownik.android.route

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteProxy
import pl.hejtownik.core.route.RouteState

class FakeRoutePolicy(
    override val mode: RouteMode = RouteMode.Off,
    state: RouteState = RouteState.Off,
    private val proxy: RouteProxy = RouteProxy.System,
) : RoutePolicy {
    override val state: StateFlow<RouteState> = MutableStateFlow(state)
    override val epoch: StateFlow<Int> = MutableStateFlow(0)
    override fun proxyFor(): RouteProxy = proxy
}
