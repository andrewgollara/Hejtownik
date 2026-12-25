package pl.hejtownik.android.route

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import pl.hejtownik.core.route.RouteController
import pl.hejtownik.core.route.RouteMode

class RouteModeStore(private val prefs: SharedPreferences) {

    fun read(): RouteMode {
        val stored = try {
            prefs.getString(KEY, null)
        } catch (_: ClassCastException) {

            return RouteMode.Tor
        } ?: return RouteMode.Off
        return RouteMode.entries.firstOrNull { it.name == stored } ?: RouteMode.Tor
    }

    fun fallBackFromTor(): Boolean {
        val stored = try {
            prefs.getString(KEY, null)
        } catch (_: ClassCastException) {
            return false
        }
        if (stored != RouteMode.Tor.name) return false
        return prefs.edit().putString(KEY, RouteMode.Off.name).putBoolean(NOTICE_KEY, true).commit()
    }

    fun torHeldNoticePending(): Boolean = try {
        prefs.getBoolean(NOTICE_KEY, false)
    } catch (_: ClassCastException) {
        false
    }

    fun clearTorHeldNotice() {
        prefs.edit().remove(NOTICE_KEY).commit()
    }

    fun write(mode: RouteMode) {
        check(prefs.edit().putString(KEY, mode.name).commit()) { "the routing mode could not be saved" }
    }

    companion object {
        private const val FILE = "hejtownik_route"
        private const val KEY = "mode"
        private const val NOTICE_KEY = "tor_held_notice"

        fun of(context: Context): RouteModeStore = RouteModeStore(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }
}

class TorHeldNotice(pending: Boolean, private val clear: () -> Unit = {}) {
    private val mutable = MutableStateFlow(pending)
    val pending: StateFlow<Boolean> get() = mutable

    fun dismiss() {
        if (!mutable.value) return
        mutable.value = false
        clear()
    }

    companion object {
        fun none() = TorHeldNotice(pending = false)
    }
}

fun routeControllerFor(store: RouteModeStore, torOffered: Boolean = true, afterWrite: (RouteMode) -> Unit = {}): RouteController {
    if (!torOffered) store.fallBackFromTor() else if (store.torHeldNoticePending()) store.clearTorHeldNotice()
    return RouteController(store.read()) { mode ->
        store.write(mode)
        afterWrite(mode)
    }
}
