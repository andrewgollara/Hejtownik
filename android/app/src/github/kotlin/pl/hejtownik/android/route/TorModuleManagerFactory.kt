package pl.hejtownik.android.route

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.tor.TorModulePins
import java.net.URI

fun createTorModuleManager(context: Context, scope: CoroutineScope, policy: RoutePolicy): TorModuleManager {
    val store = torModuleStore(context)
    val table = TorModulePins.table
    val abis = Build.SUPPORTED_ABIS.toList()

    val debugAuthority = debugBaseUrlOverride()?.let { runCatching { URI(it.trim()).rawAuthority }.getOrNull() }
    val addresses = TorDownloadAddressPolicy(debugAuthority)
    return TorModuleManager(
        inventory = DeviceTorModule(store, table, abis, torDataDir(context)),
        installer = HttpTorModuleInstaller(store, table, abis, OkHttpTorModuleTransport(addresses), addresses = addresses),
        scope = scope,
        policy = policy,
    )
}
