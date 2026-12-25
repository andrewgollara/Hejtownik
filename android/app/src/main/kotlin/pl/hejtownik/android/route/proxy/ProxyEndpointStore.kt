package pl.hejtownik.android.route.proxy

import android.content.Context
import android.content.SharedPreferences

sealed interface ProxyStored {
    data object Missing : ProxyStored

    data object Invalid : ProxyStored

    data class Saved(val endpoint: ProxyEndpoint) : ProxyStored
}

interface ProxyEndpointStore {
    fun read(): ProxyStored

    fun write(endpoint: ProxyEndpoint, confirmed: Boolean): Boolean

    fun clear(): Boolean
}

class PrefsProxyEndpointStore(private val prefs: SharedPreferences) : ProxyEndpointStore {

    override fun read(): ProxyStored {
        val host: String?
        val port: Int
        val confirmed: Boolean
        try {
            host = prefs.getString(HOST, null)
            port = prefs.getInt(PORT, 0)
            confirmed = prefs.getBoolean(CONFIRMED, false)
        } catch (_: ClassCastException) {
            return ProxyStored.Invalid
        }
        if (host == null && !prefs.contains(PORT)) return ProxyStored.Missing
        val parsed = ProxyEndpointParser.parse("$host:$port") as? ProxyParse.Valid ?: return ProxyStored.Invalid

        if (parsed.endpoint.host != host) return ProxyStored.Invalid
        if (parsed.endpoint.needsConfirmation && !confirmed) return ProxyStored.Invalid
        return ProxyStored.Saved(parsed.endpoint)
    }

    override fun write(endpoint: ProxyEndpoint, confirmed: Boolean): Boolean {
        if (endpoint.needsConfirmation && !confirmed) return false

        if ((ProxyEndpointParser.parse(endpoint.text()) as? ProxyParse.Valid)?.endpoint != endpoint) return false
        val saved = prefs.edit().putString(HOST, endpoint.host).putInt(PORT, endpoint.port).putBoolean(CONFIRMED, endpoint.needsConfirmation).commit()
        return saved && read() == ProxyStored.Saved(endpoint)
    }

    override fun clear(): Boolean = prefs.edit().remove(HOST).remove(PORT).remove(CONFIRMED).commit() && read() == ProxyStored.Missing

    companion object {

        private const val FILE = "hejtownik_route"
        private const val HOST = "proxy_host"
        private const val PORT = "proxy_port"
        private const val CONFIRMED = "proxy_other_confirmed"

        fun of(context: Context): PrefsProxyEndpointStore =
            PrefsProxyEndpointStore(context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE))
    }
}
