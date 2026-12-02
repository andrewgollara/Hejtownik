package pl.hejtownik.core.link

internal class WebUrl(
    val scheme: String,
    val host: String,
    val port: Int?,
    val path: String,
    val query: String?,
    val fragment: String?,
)

private const val MAX_HOST_LENGTH = 253
private const val MAX_LABEL_LENGTH = 63
private const val MAX_PORT = 65_535

internal fun parseWebUrl(raw: String): WebUrl? {
    if (raw.isEmpty() || raw.any { it.isWhitespace() || it.isISOControl() || it.category == CharCategory.FORMAT || it == '\\' }) return null
    val scheme = when {
        raw.startsWith("https://", ignoreCase = true) -> "https"
        raw.startsWith("http://", ignoreCase = true) -> "http"
        else -> return null
    }
    val afterScheme = raw.substring(scheme.length + 3)
    val authorityEnd = afterScheme.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) afterScheme.length else it }
    val authority = afterScheme.substring(0, authorityEnd)
    if ('@' in authority) return null

    val hostText: String
    var port: Int? = null
    val colon = authority.indexOf(':')
    if (colon < 0) {
        hostText = authority
    } else {
        hostText = authority.substring(0, colon)
        val portText = authority.substring(colon + 1)
        if (portText.isEmpty() || portText.length > 5 || !portText.all { it in '0'..'9' }) return null
        port = portText.toInt().takeIf { it in 1..MAX_PORT } ?: return null
    }
    if (!isPlainHostName(hostText)) return null

    var rest = afterScheme.substring(authorityEnd)
    val hash = rest.indexOf('#')
    val fragment = if (hash >= 0) rest.substring(hash + 1) else null
    if (hash >= 0) rest = rest.substring(0, hash)
    val question = rest.indexOf('?')
    val query = if (question >= 0) rest.substring(question + 1) else null
    val path = if (question >= 0) rest.substring(0, question) else rest
    return WebUrl(scheme = scheme, host = hostText.lowercase(), port = port, path = path, query = query, fragment = fragment)
}

private fun isPlainHostName(host: String): Boolean {
    if (host.isEmpty() || host.length > MAX_HOST_LENGTH) return false
    if (!host.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '.' }) return false
    return host.split('.').all { label -> label.length in 1..MAX_LABEL_LENGTH && !label.startsWith('-') && !label.endsWith('-') }
}

internal fun hostMatches(host: String, domain: String): Boolean {
    if (host == domain) return true
    if (!host.endsWith(".$domain")) return false
    return host.removeSuffix(".$domain").split('.').none { it.isEmpty() }
}
