package pl.hejtownik.android.ui.route

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.route.RouteLine
import pl.hejtownik.android.route.routeModeNameRes
import pl.hejtownik.core.route.RouteMode

@Composable
internal fun RouteLine.text(): String {
    val resolved = args.map { if (it is RouteMode) stringResource(routeModeNameRes(it)) else it }
    return stringResource(res, *resolved.toTypedArray())
}
