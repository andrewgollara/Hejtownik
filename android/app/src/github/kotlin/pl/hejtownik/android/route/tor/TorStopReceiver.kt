package pl.hejtownik.android.route.tor

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import org.koin.core.context.GlobalContext
import pl.hejtownik.android.route.RouteChange
import pl.hejtownik.android.route.RouteSwitcher
import java.util.concurrent.atomic.AtomicBoolean

class TorStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {

        if (context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == true) return
        val switcher = GlobalContext.getOrNull()?.get<RouteSwitcher>() ?: return
        val pending = goAsync()
        val finished = AtomicBoolean(false)
        val finish = { if (finished.compareAndSet(false, true)) pending.finish() }
        Handler(Looper.getMainLooper()).postDelayed(finish, HOLD_MILLIS)
        if (switcher.disableAndThen { finish() } == RouteChange.NoControl) finish()
    }

    private companion object {
        const val HOLD_MILLIS = 8_000L
    }
}
