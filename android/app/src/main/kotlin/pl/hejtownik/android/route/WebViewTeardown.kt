package pl.hejtownik.android.route

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

fun WebViewGate.watch(allowed: WebViewAccess.Allowed, scope: CoroutineScope, onRevoked: () -> Unit): Job = scope.launch {
    access.collect {
        if (!permits(allowed)) {
            onRevoked()
            cancel()
        }
    }
}
