package pl.hejtownik.android.ui

import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.lang.ref.WeakReference
import java.util.WeakHashMap

class SecureHolds(private val apply: (secure: Boolean) -> Unit) {
    private var holders = 0

    val count: Int get() = holders

    fun acquire() {
        holders++
        if (holders == 1) apply(true)
    }

    fun release() {
        if (holders == 0) return
        holders--
        if (holders == 0) apply(false)
    }
}

private val holdsByWindow = WeakHashMap<Window, SecureHolds>()

private fun holdsOf(window: Window): SecureHolds = holdsByWindow.getOrPut(window) {
    val ref = WeakReference(window)
    SecureHolds { secure ->
        ref.get()?.let { if (secure) it.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else it.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

@Composable
fun SecureWindowWhile(secure: Boolean) {
    val activity = LocalActivity.current
    DisposableEffect(activity, secure) {
        val holds = if (secure) activity?.window?.let(::holdsOf) else null
        holds?.acquire()
        onDispose { holds?.release() }
    }
}
