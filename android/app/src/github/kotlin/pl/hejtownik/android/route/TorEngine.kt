package pl.hejtownik.android.route

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.android.route.tor.PlatformTorLink
import pl.hejtownik.android.route.tor.PlatformTorStarter
import pl.hejtownik.android.route.tor.TorKeeper
import pl.hejtownik.android.route.tor.TorRoute
import pl.hejtownik.tor.TorModulePins

fun platformTorEngine(context: Context, scope: CoroutineScope, foreground: StateFlow<Boolean>, keepInBackground: Flow<Boolean>): RouteEngine = TorRoute(
    link = PlatformTorLink(context),
    keeper = TorKeeper(PlatformTorStarter(context), foreground, keepInBackground),
    inventory = DeviceTorModule(torModuleStore(context), TorModulePins.table, Build.SUPPORTED_ABIS.toList(), torDataDir(context)),
    scope = scope,
)
