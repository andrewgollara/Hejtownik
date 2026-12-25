package pl.hejtownik.android.route.wg

import android.content.Context

@Suppress("UNUSED_PARAMETER")
fun platformTunnelBackend(context: Context): TunnelBackend = NoTunnelBackend
