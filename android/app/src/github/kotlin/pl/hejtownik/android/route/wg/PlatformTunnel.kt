package pl.hejtownik.android.route.wg

import android.content.Context

fun platformTunnelBackend(context: Context): TunnelBackend = GoTunnelBackend(context)
