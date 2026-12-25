package pl.hejtownik.tor

object TorControlReplies {
    private val progress = Regex("""(?:^|\s)PROGRESS=(\d{1,3})(?:\s|$)""")

    fun bootstrapPercent(reply: String?): Int? {
        val value = progress.find(reply ?: return null)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        return value.takeIf { it in 0..100 }
    }

    fun loopbackPort(reply: String?): Int? {
        val entries = (reply ?: return null).trim().split(Regex("\\s+")).map { it.trim('"') }.filter { it.isNotEmpty() }
        if (entries.isEmpty()) return null
        var ipv4: Int? = null
        for (entry in entries) {
            val host = entry.substringBeforeLast(':', missingDelimiterValue = "")
            val port = entry.substringAfterLast(':', missingDelimiterValue = "").takeIf { it.all { c -> c in '0'..'9' } }?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            when (host) {
                "127.0.0.1" -> if (ipv4 == null) ipv4 = port
                "[::1]" -> Unit
                else -> return null
            }
        }
        return ipv4
    }
}
