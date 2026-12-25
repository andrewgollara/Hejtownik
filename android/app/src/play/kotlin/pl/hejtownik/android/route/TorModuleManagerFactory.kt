package pl.hejtownik.android.route

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import pl.hejtownik.core.route.RoutePolicy

@Suppress("UNUSED_PARAMETER")
fun createTorModuleManager(context: Context, scope: CoroutineScope, policy: RoutePolicy): TorModuleManager = TorModuleManager.none()
