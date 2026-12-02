package pl.hejtownik.core.auth

internal class CookieJar {
    private val cookies = LinkedHashMap<String, String>()

    val size: Int get() = cookies.size

    operator fun get(name: String): String? = cookies[name]

    fun names(): Set<String> = cookies.keys.toSet()

    fun snapshot(): Map<String, String> = LinkedHashMap(cookies)

    fun removeWhere(predicate: (String) -> Boolean) {
        cookies.keys.removeAll(predicate)
    }

    fun absorb(setCookieHeaders: List<String>) {
        for (header in setCookieHeaders) {
            for (single in splitFoldedSetCookie(header)) absorbOne(single)
        }
    }

    fun cookieHeader(): String? =
        if (cookies.isEmpty()) null else cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }

    override fun toString(): String = "CookieJar(names=${cookies.keys})"

    private fun absorbOne(header: String) {
        val parts = header.split(';')
        val pair = parts[0].trim()
        val eq = pair.indexOf('=')
        if (eq <= 0) return
        val name = pair.substring(0, eq).trim()
        val value = pair.substring(eq + 1).trim()
        val maxAgeExpired = parts.drop(1).any { attribute ->
            val keyValue = attribute.trim().split('=', limit = 2)
            keyValue[0].trim().equals("max-age", ignoreCase = true) &&
                (keyValue.getOrNull(1)?.trim()?.toLongOrNull() ?: 1L) <= 0L
        }
        if (name.isEmpty()) return
        if (value.isEmpty() || maxAgeExpired) cookies.remove(name) else cookies[name] = value
    }

    companion object {

        private const val TOKEN_SYMBOLS = "!#\$%&'*+-.^_`|~"

        fun splitFoldedSetCookie(value: String): List<String> {
            val cookies = ArrayList<String>()
            var start = 0
            var i = 0
            while (i < value.length) {
                val nextStart = if (value[i] == ',') cookieStartAfterComma(value, i + 1) else -1
                if (nextStart >= 0) {
                    cookies += value.substring(start, i)
                    start = nextStart
                    i = nextStart
                } else {
                    i++
                }
            }
            cookies += value.substring(start)
            return cookies.map { it.trim() }.filter { it.isNotEmpty() }
        }

        private fun cookieStartAfterComma(value: String, from: Int): Int {
            var pos = from
            while (pos < value.length && isWhitespace(value[pos])) pos++
            if (pos == from) return -1
            val nameStart = pos
            while (pos < value.length && isTokenChar(value[pos])) pos++
            return if (pos > nameStart && pos < value.length && value[pos] == '=') nameStart else -1
        }

        private fun isWhitespace(c: Char): Boolean =
            c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C'

        private fun isTokenChar(c: Char): Boolean =
            c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in TOKEN_SYMBOLS
    }
}
