package pl.hejtownik.android.route.proxy

import pl.hejtownik.core.route.RouteProxy

enum class ProxyHostClass { Loopback, Private, Other }

data class ProxyEndpoint(val host: String, val port: Int) {
    val hostClass: ProxyHostClass get() = classify(host)

    val needsConfirmation: Boolean get() = hostClass == ProxyHostClass.Other

    fun text(): String = "$host:$port"

    companion object {
        fun classify(host: String): ProxyHostClass {
            val o = host.split('.').map { it.toIntOrNull() ?: return ProxyHostClass.Other }
            if (o.size != 4) return ProxyHostClass.Other
            return when {
                o[0] == 127 -> ProxyHostClass.Loopback
                o[0] == 10 -> ProxyHostClass.Private
                o[0] == 172 && o[1] in 16..31 -> ProxyHostClass.Private
                o[0] == 192 && o[1] == 168 -> ProxyHostClass.Private
                o[0] == 169 && o[1] == 254 -> ProxyHostClass.Private

                o[0] == 100 && o[1] in 64..127 -> ProxyHostClass.Private
                else -> ProxyHostClass.Other
            }
        }
    }
}

enum class ProxyRejectKind {
    Empty,
    TooLong,

    Credentials,

    Scheme,

    NotAnAddress,

    BadAddress,
    NoPort,
    BadPort,
}

sealed interface ProxyParse {
    data class Valid(val endpoint: ProxyEndpoint) : ProxyParse

    data class Rejected(val kind: ProxyRejectKind) : ProxyParse
}

object ProxyEndpointParser {
    private const val MAX_LENGTH = 64

    fun parse(text: String): ProxyParse {
        val input = text.trim()
        if (input.isEmpty()) return reject(ProxyRejectKind.Empty)
        if (input.length > MAX_LENGTH) return reject(ProxyRejectKind.TooLong)
        if ('@' in input) return reject(ProxyRejectKind.Credentials)
        if ("://" in input) return reject(ProxyRejectKind.Scheme)
        val colons = input.count { it == ':' }
        if (colons == 0) return reject(ProxyRejectKind.NoPort)

        if (colons > 1) return reject(ProxyRejectKind.NotAnAddress)
        val hostText = input.substringBefore(':')
        val portText = input.substringAfter(':')
        val host = if (hostText.equals("localhost", ignoreCase = true)) RouteProxy.Loopback else hostText
        if (!RouteProxy.isIpv4Literal(host)) return reject(ProxyRejectKind.NotAnAddress)

        if (!RouteProxy.isUsableProxyHost(host)) return reject(ProxyRejectKind.BadAddress)
        val port = portText.takeIf { it.isNotEmpty() && it.length <= 5 && it.all { c -> c in '0'..'9' } }?.toIntOrNull()

        if (port == null || port !in 2..65535) return reject(ProxyRejectKind.BadPort)
        return ProxyParse.Valid(ProxyEndpoint(host, port))
    }

    private fun reject(kind: ProxyRejectKind) = ProxyParse.Rejected(kind)
}
