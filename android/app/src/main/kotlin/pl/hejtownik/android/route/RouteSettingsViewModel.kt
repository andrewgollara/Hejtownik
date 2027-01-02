package pl.hejtownik.android.route

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.hejtownik.android.route.proxy.ProxyEditUi
import pl.hejtownik.android.route.proxy.ProxyEndpoint
import pl.hejtownik.android.route.proxy.ProxyEndpointParser
import pl.hejtownik.android.route.proxy.ProxyParse
import pl.hejtownik.android.route.proxy.ProxyRoute
import pl.hejtownik.android.route.proxy.ProxySetup
import pl.hejtownik.android.route.wg.WgConfig
import pl.hejtownik.android.route.wg.WgConfigParser
import pl.hejtownik.android.route.wg.WgImportUi
import pl.hejtownik.android.route.wg.WgParse
import pl.hejtownik.android.route.wg.WgReject
import pl.hejtownik.android.route.wg.WgRejectKind
import pl.hejtownik.android.route.wg.WgSetup
import pl.hejtownik.android.route.wg.WireGuardRoute
import pl.hejtownik.core.route.ProbeOutcome
import pl.hejtownik.core.route.RouteMode
import pl.hejtownik.core.route.RouteProbe
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.RouteState

data class RouteSettingsUi(
    val view: RouteView = RouteView(RouteMode.Off, RouteState.Off),
    val tor: RouteAvailability = RouteAvailability.Available,
    val wireGuard: RouteAvailability = RouteAvailability.Available,
    val checkResult: RouteCheck? = null,
    val wgSetup: WgSetup = WgSetup.None,
    val wgImport: WgImportUi? = null,
    val module: TorModuleState = TorModuleState.Hidden,
    val askRemoval: Boolean = false,
    val torNotificationHidden: Boolean = false,
    val proxy: RouteAvailability = RouteAvailability.Unavailable(RouteUnavailable.NoProxy),
    val proxySetup: ProxySetup = ProxySetup.None,
    val proxyEdit: ProxyEditUi = ProxyEditUi.None,
    val offersTor: Boolean = true,
    val offersWireGuard: Boolean = true,
    val torHeldNotice: Boolean = false,
    val serverTestOffered: Boolean = false,
    val serverTest: ServerTestUi = ServerTestUi(),
) {
    fun offers(mode: RouteMode): Boolean = when (mode) {
        RouteMode.Off, RouteMode.Proxy -> true
        RouteMode.Tor -> offersTor
        RouteMode.WireGuard -> offersWireGuard
    }

    val checkAsked: Boolean get() = checkResult != null

    fun availability(mode: RouteMode): RouteAvailability = when (mode) {
        RouteMode.Off -> RouteAvailability.Available
        RouteMode.Tor -> tor
        RouteMode.WireGuard -> wireGuard
        RouteMode.Proxy -> proxy
    }
}

data class ServerTestUi(
    val mode: RouteMode? = null,
    val running: Boolean = false,
    val route: ProbeOutcome? = null,
    val askDirect: Boolean = false,
    val directRunning: Boolean = false,
    val direct: ProbeOutcome? = null,
)

class RouteSettingsViewModel(
    private val switcher: RouteSwitcher,
    private val wireGuard: WireGuardRoute? = null,
    private val module: TorModuleManager = TorModuleManager.none(),
    private val proxy: ProxyRoute? = null,
    private val offersTor: Boolean = true,
    private val offersWireGuard: Boolean = true,
    private val torHeldNotice: TorHeldNotice = TorHeldNotice.none(),
    private val notificationsAllowed: () -> Boolean = { true },
    private val probe: RouteProbe? = null,
) : ViewModel() {

    private val serverTestFlow = MutableStateFlow(ServerTestUi())

    private val checked = MutableStateFlow<Pair<RouteMode, RouteCheck>?>(null)
    private val importing = MutableStateFlow<WgImportUi?>(null)
    private val notificationsOk = MutableStateFlow(notificationsAllowed())

    fun notificationsChanged() {
        notificationsOk.value = notificationsAllowed()
    }

    @Volatile
    private var pending: WgConfig? = null

    private fun policy(): RoutePolicy = switcher.policy

    private val setupFlow: Flow<WgSetup> = wireGuard?.setup ?: flowOf(WgSetup.None)

    private val moduleFlow: Flow<Pair<TorModuleState, Boolean>> = combine(module.state, module.askRemoval) { moduleState, ask -> moduleState to ask }

    private val proxyEditing = MutableStateFlow<ProxyEditUi>(ProxyEditUi.None)

    @Volatile
    private var pendingProxy: ProxyEndpoint? = null

    private val proxyFlow: Flow<Pair<ProxySetup, ProxyEditUi>> = combine(proxy?.setup ?: flowOf(ProxySetup.None), proxyEditing) { setup, edit -> setup to edit }

    private val moduleAndProxy: Flow<Pair<Pair<TorModuleState, Boolean>, Pair<ProxySetup, ProxyEditUi>>> = combine(moduleFlow, proxyFlow) { moduleAsk, proxyState -> moduleAsk to proxyState }

    private val importNotificationsAndNotice: Flow<Triple<WgImportUi?, Boolean, Boolean>> =
        combine(importing, notificationsOk, torHeldNotice.pending) { importUi, ok, notice -> Triple(importUi, ok, notice) }

    val state: StateFlow<RouteSettingsUi> = combine(policy().view(), checked, setupFlow, importNotificationsAndNotice, moduleAndProxy) { view, asked, setup, importAndOk, moduleAndProxyState ->
        val moduleAsk = moduleAndProxyState.first
        RouteSettingsUi(
            view = view,
            tor = switcher.availability(RouteMode.Tor),
            wireGuard = switcher.availability(RouteMode.WireGuard),
            offersTor = offersTor,
            offersWireGuard = offersWireGuard,
            proxy = switcher.availability(RouteMode.Proxy),
            proxySetup = moduleAndProxyState.second.first,
            proxyEdit = moduleAndProxyState.second.second,

            checkResult = asked?.takeIf { it.first == view.mode }?.second,
            wgSetup = setup,
            wgImport = importAndOk.first,
            torHeldNotice = importAndOk.third,
            module = moduleAsk.first,
            askRemoval = moduleAsk.second,
            torNotificationHidden = view.mode == RouteMode.Tor && !importAndOk.second,
            serverTestOffered = probe != null && view.mode.viaProxy && view.state == RouteState.Ready,
        )
    }.combine(serverTestFlow) { ui, test ->
        ui.copy(serverTest = test.takeIf { it.mode == ui.view.mode } ?: ServerTestUi())
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        RouteSettingsUi(
            view = RouteView(policy().mode, policy().state.value),
            tor = switcher.availability(RouteMode.Tor),
            wireGuard = switcher.availability(RouteMode.WireGuard),
            offersTor = offersTor,
            offersWireGuard = offersWireGuard,
            proxy = switcher.availability(RouteMode.Proxy),
            proxySetup = proxy?.setup?.value ?: ProxySetup.None,
            wgSetup = wireGuard?.setup?.value ?: WgSetup.None,
            module = module.state.value,
            askRemoval = module.askRemoval.value,
            torNotificationHidden = policy().mode == RouteMode.Tor && !notificationsOk.value,
            torHeldNotice = torHeldNotice.pending.value,
        ),
    )

    fun testServer() {
        val route = probe ?: return
        val mode = policy().mode
        if (!mode.viaProxy || policy().state.value != RouteState.Ready) return
        if (serverTestFlow.value.running) return
        serverTestFlow.value = ServerTestUi(mode = mode, running = true)
        viewModelScope.launch {
            val outcome = route.viaRoute()
            serverTestFlow.update { if (it.mode == mode) it.copy(running = false, route = outcome) else it }
        }
    }

    fun askDirectTest() {
        serverTestFlow.update { if (it.mode == policy().mode && it.route != null && !it.directRunning) it.copy(askDirect = true) else it }
    }

    fun cancelDirectTest() {
        serverTestFlow.update { it.copy(askDirect = false) }
    }

    fun confirmDirectTest() {
        val route = probe ?: return
        val current = serverTestFlow.value
        val mode = current.mode ?: return
        if (!current.askDirect || mode != policy().mode) return
        serverTestFlow.value = current.copy(askDirect = false, directRunning = true, direct = null)
        viewModelScope.launch {
            val outcome = route.withoutRoute()
            serverTestFlow.update { if (it.mode == mode) it.copy(directRunning = false, direct = outcome) else it }
        }
    }

    fun clearServerTest() {
        serverTestFlow.value = ServerTestUi()
    }

    override fun onCleared() = clearServerTest()

    init {
        viewModelScope.launch { policy().view().map { it.mode to (it.state == RouteState.Ready) }.distinctUntilChanged().collect { clearServerTest() } }

        module.refresh()
    }

    fun select(mode: RouteMode): RouteChange {
        checked.value = null

        if (!offers(mode)) return RouteChange.Unavailable(RouteUnavailable.NotInThisVersion)

        if (mode == RouteMode.Tor && policy().mode != RouteMode.Tor && module.state.value.blocksTor &&
            switcher.availability(RouteMode.Tor) == RouteAvailability.Available
        ) {
            return RouteChange.ModuleNeeded
        }
        return switcher.select(mode)
    }

    private fun offers(mode: RouteMode): Boolean = when (mode) {
        RouteMode.Tor -> offersTor
        RouteMode.WireGuard -> offersWireGuard
        RouteMode.Off, RouteMode.Proxy -> true
    }

    fun dismissTorHeldNotice() = torHeldNotice.dismiss()

    fun disable() {
        checked.value = null
        switcher.disable()
    }

    fun retry() = switcher.retry()

    fun check() {
        val mode = policy().mode
        if (mode == RouteMode.Off) return
        viewModelScope.launch { checked.value = mode to switcher.check(mode) }
    }



    fun importText(text: String) {
        if (wireGuard == null) return
        when (val parsed = WgConfigParser.parse(text)) {
            is WgParse.Valid -> {
                pending = parsed.config
                importing.value = WgImportUi.Preview(parsed.config.summary)
            }
            is WgParse.Rejected -> {
                pending = null
                importing.value = WgImportUi.Rejected(parsed.reject)
            }
        }
    }

    fun fileUnreadable() {
        if (wireGuard == null) return
        pending = null
        importing.value = WgImportUi.Unreadable
    }

    fun fileTooBig() {
        if (wireGuard == null) return
        pending = null
        importing.value = WgImportUi.Rejected(WgReject(WgRejectKind.TooLong))
    }

    fun confirmImport() {
        val route = wireGuard ?: return
        val config = pending ?: return
        pending = null
        viewModelScope.launch {

            val saved = withContext(NonCancellable) { route.save(config) }
            importing.value = if (saved) null else WgImportUi.NotSaved
            if (saved && policy().mode == RouteMode.WireGuard) switcher.retry()
        }
    }

    fun cancelImport() {
        pending = null
        importing.value = null
    }

    fun deleteWireGuard() {
        val route = wireGuard ?: return
        if (policy().mode == RouteMode.WireGuard) {
            checked.value = null
            switcher.disableAndThen { route.delete() }
        } else {
            viewModelScope.launch { withContext(NonCancellable) { route.delete() } }
        }
    }

    fun consentIntent(): Intent? = wireGuard?.consentIntent()

    fun onConsentResult(granted: Boolean) {
        if (granted) switcher.retry()
    }



    fun saveProxy(text: String) {
        if (proxy == null) return
        when (val parsed = ProxyEndpointParser.parse(text)) {
            is ProxyParse.Rejected -> {
                pendingProxy = null
                proxyEditing.value = ProxyEditUi.Rejected(parsed.kind)
            }
            is ProxyParse.Valid ->
                if (parsed.endpoint.needsConfirmation) {
                    pendingProxy = parsed.endpoint
                    proxyEditing.value = ProxyEditUi.Confirm(parsed.endpoint)
                } else {
                    keepProxy(parsed.endpoint, confirmed = false)
                }
        }
    }

    fun confirmProxy() {
        val endpoint = pendingProxy ?: return
        pendingProxy = null
        keepProxy(endpoint, confirmed = true)
    }

    fun cancelProxyEdit() {
        pendingProxy = null
        proxyEditing.value = ProxyEditUi.None
    }

    private fun keepProxy(endpoint: ProxyEndpoint, confirmed: Boolean) {
        val route = proxy ?: return
        val saved = route.save(endpoint, confirmed)
        proxyEditing.value = if (saved) ProxyEditUi.None else ProxyEditUi.NotSaved

        if (saved && policy().mode == RouteMode.Proxy) switcher.retry()
    }

    fun deleteProxy() {
        val route = proxy ?: return
        if (policy().mode == RouteMode.Proxy) {
            checked.value = null
            switcher.disableAndThen { route.delete() }
        } else {
            route.delete()
        }
    }

    fun downloadModule() {
        if (offersTor) module.download()
    }

    fun cancelDownload() {
        if (offersTor) module.cancel()
    }

    fun removeModule() {
        if (offersTor) module.remove()
    }

    fun keepModule() {
        if (offersTor) module.keepModule()
    }
}
