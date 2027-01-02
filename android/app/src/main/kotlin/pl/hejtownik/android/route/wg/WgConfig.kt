package pl.hejtownik.android.route.wg

import java.util.Base64

enum class WgRejectKind {
    Empty,
    TooLong,
    Syntax,
    UnknownSection,
    UnknownOption,
    Script,
    DuplicateOption,
    NoInterface,
    ManyInterfaces,
    NoPeer,
    ManyPeers,
    MissingPrivateKey,
    BadPrivateKey,
    MissingAddress,
    BadAddress,
    MissingDns,
    BadDns,
    BadMtu,
    BadListenPort,
    MissingPublicKey,
    BadPublicKey,
    BadPresharedKey,
    MissingEndpoint,
    BadEndpoint,
    MissingAllowedIps,
    BadAllowedIps,
    NotFullTunnelV4,
    NotFullTunnelV6,
    BadKeepalive,
}

data class WgReject(val kind: WgRejectKind, val line: Int? = null)

sealed interface WgParse {
    class Valid(val config: WgConfig) : WgParse {
        override fun toString(): String = "Valid(redacted)"
    }

    data class Rejected(val reject: WgReject) : WgParse
}

data class WgSummary(
    val endpoint: String,
    val publicKey: String,
    val dns: List<String>,
    val allowedIps: List<String>,
)

class WgConfig internal constructor(
    private val privateKey: String,
    private val addresses: List<String>,
    val dnsServers: List<String>,
    private val searchDomains: List<String>,
    private val mtu: Int?,
    private val listenPort: Int?,
    val peerPublicKey: String,
    private val presharedKey: String?,
    private val endpoint: String,
    private val allowedIps: List<String>,
    private val keepalive: String?,
) {
    val summary: WgSummary = WgSummary(endpoint, peerPublicKey, dnsServers + searchDomains, allowedIps)

    fun canonicalText(): String = buildString {
        appendLine("[Interface]")
        appendLine("PrivateKey = $privateKey")
        appendLine("Address = ${addresses.joinToString(", ")}")
        appendLine("DNS = ${(dnsServers + searchDomains).joinToString(", ")}")
        mtu?.let { appendLine("MTU = $it") }
        listenPort?.let { appendLine("ListenPort = $it") }
        appendLine()
        appendLine("[Peer]")
        appendLine("PublicKey = $peerPublicKey")
        presharedKey?.let { appendLine("PresharedKey = $it") }
        appendLine("Endpoint = $endpoint")
        appendLine("AllowedIPs = ${allowedIps.joinToString(", ")}")
        keepalive?.let { appendLine("PersistentKeepalive = $it") }
    }

    fun pokeServer(): String? {
        val families = addresses.map { ':' in it }.toSet()
        return dnsServers.firstOrNull { (':' in it) in families } ?: dnsServers.firstOrNull()
    }

    override fun toString(): String = "WgConfig(redacted)"
}

object WgConfigParser {
    const val MAX_CHARS: Int = 16 * 1024
    const val MTU_MIN: Int = 1280
    const val MTU_MAX: Int = 1500

    private val scriptKeys = setOf("preup", "postup", "predown", "postdown")
    private val interfaceKeys = setOf("privatekey", "address", "dns", "mtu", "listenport", "includedapplications", "excludedapplications")
    private val peerKeys = setOf("publickey", "presharedkey", "endpoint", "allowedips", "persistentkeepalive")

    private class Rejection(val reject: WgReject) : Exception()

    private fun fail(kind: WgRejectKind, line: Int? = null): Nothing = throw Rejection(WgReject(kind, line))

    fun parse(text: String): WgParse = try {
        WgParse.Valid(build(text))
    } catch (e: Rejection) {
        WgParse.Rejected(e.reject)
    } catch (_: Exception) {

        WgParse.Rejected(WgReject(WgRejectKind.Syntax))
    }

    private class Section(val isInterface: Boolean) {
        val values = mutableMapOf<String, MutableList<Pair<String, Int>>>()
    }

    private fun build(raw: String): WgConfig {
        if (raw.length > MAX_CHARS) fail(WgRejectKind.TooLong)
        val sections = mutableListOf<Section>()
        var current: Section? = null
        raw.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n').split('\n').forEachIndexed { index, rawLine ->
            val number = index + 1
            val line = rawLine.substringBefore('#').trim()
            if (line.isEmpty()) return@forEachIndexed
            if (line.startsWith("[")) {
                if (!line.endsWith("]")) fail(WgRejectKind.Syntax, number)
                current = when (line.substring(1, line.length - 1).trim().lowercase()) {
                    "interface" -> Section(true)
                    "peer" -> Section(false)
                    else -> fail(WgRejectKind.UnknownSection, number)
                }.also { sections += it }
                return@forEachIndexed
            }
            val section = current ?: fail(WgRejectKind.Syntax, number)
            val eq = line.indexOf('=')
            if (eq <= 0) fail(WgRejectKind.Syntax, number)
            val key = line.substring(0, eq).trim().lowercase()
            val value = line.substring(eq + 1).trim()
            when {
                key in scriptKeys -> fail(WgRejectKind.Script, number)
                key !in (if (section.isInterface) interfaceKeys else peerKeys) -> fail(WgRejectKind.UnknownOption, number)
            }
            section.values.getOrPut(key) { mutableListOf() } += value to number
        }
        if (sections.isEmpty()) fail(WgRejectKind.Empty)
        val interfaces = sections.filter { it.isInterface }
        val peers = sections.filterNot { it.isInterface }
        if (interfaces.isEmpty()) fail(WgRejectKind.NoInterface)
        if (interfaces.size > 1) fail(WgRejectKind.ManyInterfaces)
        if (peers.isEmpty()) fail(WgRejectKind.NoPeer)
        if (peers.size > 1) fail(WgRejectKind.ManyPeers)
        return validate(interfaces.single(), peers.single())
    }

    private fun Section.single(key: String): Pair<String, Int>? {
        val all = values[key] ?: return null
        if (all.size > 1) fail(WgRejectKind.DuplicateOption, all[1].second)
        return all.single()
    }

    private fun validate(iface: Section, peer: Section): WgConfig {
        val privateKey = iface.single("privatekey") ?: fail(WgRejectKind.MissingPrivateKey)
        if (!isKey(privateKey.first)) fail(WgRejectKind.BadPrivateKey, privateKey.second)

        val addressItems = iface.values["address"].orEmpty().flatMap { (value, line) -> splitList(value).map { it to line } }
        if (addressItems.isEmpty()) fail(WgRejectKind.MissingAddress)
        for ((item, line) in addressItems) if (parseCidr(item, requirePrefix = false) == null) fail(WgRejectKind.BadAddress, line)

        val dnsItems = iface.values["dns"].orEmpty().flatMap { (value, line) -> splitList(value).map { it to line } }
        val servers = mutableListOf<String>()
        val domains = mutableListOf<String>()
        for ((item, line) in dnsItems) when {
            isIpv4(item) || isIpv6(item) -> servers += item
            isHostname(item) -> domains += item
            else -> fail(WgRejectKind.BadDns, line)
        }
        if (servers.isEmpty()) fail(WgRejectKind.MissingDns)

        val mtu = iface.single("mtu")?.let { (value, line) ->
            value.toIntOrNull()?.takeIf { it in MTU_MIN..MTU_MAX } ?: fail(WgRejectKind.BadMtu, line)
        }
        val listenPort = iface.single("listenport")?.let { (value, line) ->
            val port = value.toIntOrNull()?.takeIf { it in 0..65535 } ?: fail(WgRejectKind.BadListenPort, line)
            port.takeIf { it != 0 }
        }

        val publicKey = peer.single("publickey") ?: fail(WgRejectKind.MissingPublicKey)
        if (!isKey(publicKey.first)) fail(WgRejectKind.BadPublicKey, publicKey.second)
        val preshared = peer.single("presharedkey")?.let { (value, line) -> value.takeIf(::isKey) ?: fail(WgRejectKind.BadPresharedKey, line) }
        val endpoint = peer.single("endpoint") ?: fail(WgRejectKind.MissingEndpoint)
        if (!isEndpoint(endpoint.first)) fail(WgRejectKind.BadEndpoint, endpoint.second)

        val allowedItems = peer.values["allowedips"].orEmpty().flatMap { (value, line) -> splitList(value).map { it to line } }
        if (allowedItems.isEmpty()) fail(WgRejectKind.MissingAllowedIps)
        var defaultV4 = false
        var defaultV6 = false
        for ((item, line) in allowedItems) {
            val cidr = parseCidr(item, requirePrefix = false) ?: fail(WgRejectKind.BadAllowedIps, line)
            if (cidr.prefix == 0 && cidr.allZero) if (cidr.v6) defaultV6 = true else defaultV4 = true
        }
        if (!defaultV4) fail(WgRejectKind.NotFullTunnelV4)
        if (!defaultV6) fail(WgRejectKind.NotFullTunnelV6)

        val keepalive = peer.single("persistentkeepalive")?.let { (value, line) ->
            if (value.equals("off", ignoreCase = true)) "off" else value.toIntOrNull()?.takeIf { it in 0..65535 }?.toString() ?: fail(WgRejectKind.BadKeepalive, line)
        }
        return WgConfig(
            privateKey = privateKey.first,
            addresses = addressItems.map { it.first },
            dnsServers = servers,
            searchDomains = domains,
            mtu = mtu,
            listenPort = listenPort,
            peerPublicKey = publicKey.first,
            presharedKey = preshared,
            endpoint = endpoint.first,
            allowedIps = allowedItems.map { it.first },
            keepalive = keepalive,
        )
    }

    private fun splitList(value: String): List<String> = value.split(',').map { it.trim() }.filter { it.isNotEmpty() }



    private val keyShape = Regex("[A-Za-z0-9+/]{43}=")

    private fun isKey(value: String): Boolean =
        keyShape.matches(value) && try {
            Base64.getDecoder().decode(value).size == 32
        } catch (_: IllegalArgumentException) {
            false
        }

    private fun isIpv4(value: String): Boolean {
        val parts = value.split('.')
        return parts.size == 4 && parts.all { part -> part.length in 1..3 && part.all { it in '0'..'9' } && part.toInt() in 0..255 }
    }

    private fun isIpv6(value: String): Boolean = ipv6Groups(value) != null

    private fun ipv6Groups(value: String): List<Int>? {
        if (value.isEmpty() || value.any { !(it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.') }) return null
        if (value.count { it == ':' } < 2) return null
        val doubles = Regex("::").findAll(value).count()
        if (doubles > 1 || ":::" in value) return null
        val halves = value.split("::")
        fun groups(part: String): List<String>? = if (part.isEmpty()) emptyList() else part.split(':').takeIf { list -> list.none { it.isEmpty() } }
        val head = groups(halves[0]) ?: return null
        val tail = (if (halves.size == 2) groups(halves[1]) else emptyList()) ?: return null
        val all = (head + tail).toMutableList()

        var extra = 0
        val last = all.lastOrNull()
        if (last != null && '.' in last) {
            if (!isIpv4(last)) return null
            all.removeAt(all.lastIndex)
            extra = 2
        }
        if (all.any { '.' in it }) return null
        val parsed = mutableListOf<Int>()
        for (group in all) {
            if (group.length !in 1..4) return null
            parsed += group.toInt(16)
        }
        val count = parsed.size + extra
        if (halves.size == 2) { if (count > 7) return null } else if (count != 8) return null

        val headCount = head.size.coerceAtMost(parsed.size)
        val expanded = if (halves.size == 2) {
            val tailAndV4 = parsed.drop(headCount) + List(extra) { 0 }
            parsed.take(headCount) + List(8 - count) { 0 } + tailAndV4
        } else {
            parsed + List(extra) { 0 }
        }
        return expanded
    }

    private class Cidr(val v6: Boolean, val prefix: Int, val allZero: Boolean)

    private fun parseCidr(value: String, requirePrefix: Boolean): Cidr? {
        val slash = value.indexOf('/')
        val address = if (slash < 0) value else value.substring(0, slash)
        val prefixText = if (slash < 0) null else value.substring(slash + 1)
        if (prefixText == null && requirePrefix) return null
        if (prefixText != null && (prefixText.isEmpty() || prefixText.length > 3 || prefixText.any { it !in '0'..'9' })) return null
        return when {
            isIpv4(address) -> {
                val prefix = prefixText?.toInt() ?: 32
                if (prefix > 32) null else Cidr(false, prefix, address.split('.').all { it.toInt() == 0 })
            }
            else -> {
                val groups = ipv6Groups(address) ?: return null
                val prefix = prefixText?.toInt() ?: 128
                if (prefix > 128) null else Cidr(true, prefix, groups.all { it == 0 })
            }
        }
    }

    private val labelShape = Regex("[A-Za-z0-9]([A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

    private fun isHostname(value: String): Boolean {
        if (value.length !in 1..253) return false
        val labels = value.trimEnd('.').split('.')
        return labels.all { labelShape.matches(it) } && labels.last().any { !it.isDigit() }
    }

    private fun isEndpoint(value: String): Boolean {
        val host: String
        val port: String
        if (value.startsWith("[")) {
            val close = value.indexOf("]:")
            if (close < 0) return false
            host = value.substring(1, close)
            port = value.substring(close + 2)
            if (!isIpv6(host)) return false
        } else {
            val colon = value.lastIndexOf(':')
            if (colon <= 0 || ':' in value.substring(0, colon)) return false
            host = value.substring(0, colon)
            port = value.substring(colon + 1)
            if (!(isIpv4(host) || isHostname(host))) return false
        }
        return port.isNotEmpty() && port.length <= 5 && port.all { it in '0'..'9' } && port.toInt() in 1..65535
    }
}
