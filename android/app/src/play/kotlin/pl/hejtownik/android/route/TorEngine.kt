package pl.hejtownik.android.route

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.route.RouteMode

@Suppress("UNUSED_PARAMETER")
fun platformTorEngine(context: Context, scope: CoroutineScope, foreground: StateFlow<Boolean>, keepInBackground: Flow<Boolean>): RouteEngine = NotYetEngine(RouteMode.Tor)
