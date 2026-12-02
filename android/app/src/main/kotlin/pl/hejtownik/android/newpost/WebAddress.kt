package pl.hejtownik.android.newpost

internal fun isWebAddress(raw: String): Boolean {
    val text = raw.trim()
    if (text.isEmpty() || text.any { it.isWhitespace() || it.isISOControl() }) return false
    val rest = when {
        text.startsWith("https://", ignoreCase = true) -> text.substring("https://".length)
        text.startsWith("http://", ignoreCase = true) -> text.substring("http://".length)
        else -> return false
    }
    val authority = rest.takeWhile { it != '/' && it != '?' && it != '#' }
    if (authority.isEmpty() || '@' in authority || '\\' in authority) return false
    val host = authority.substringBefore(':')
    val port = authority.substringAfter(':', "")
    if (':' in authority && (port.isEmpty() || port.length > 5 || !port.all { it in '0'..'9' })) return false
    val labels = host.split('.')
    if (labels.size < 2) return false
    return labels.all { label -> label.isNotEmpty() && !label.startsWith('-') && !label.endsWith('-') && label.all { it.isLetterOrDigit() || it == '-' } }
}
