package pl.hejtownik.core.words

object DisplayText {
    const val RANK_MAX = 24
    const val CHIP_MAX = 30
    const val TITLE_MAX = 120
    const val NAME_LIMIT = 40

    fun sanitize(text: String?, maxChars: Int): String {
        if (text == null || maxChars <= 0) return ""
        val out = StringBuilder(minOf(text.length, maxChars + 1))
        var pendingSpace = false
        for (c in text) {
            when {
                isInvisible(c) -> Unit
                c.isWhitespace() -> pendingSpace = out.isNotEmpty()
                else -> {
                    if (pendingSpace) out.append(' ')
                    pendingSpace = false
                    out.append(c)
                }
            }
        }
        var cut = minOf(out.length, maxChars)
        if (cut < out.length && cut > 0 && out[cut - 1].isHighSurrogate()) cut--
        return out.substring(0, cut).trimEnd()
    }

    private fun isInvisible(c: Char): Boolean {
        val code = c.code
        return code < 0x20 && !c.isWhitespace() || code in 0x7f..0x9f && !c.isWhitespace() ||
            code in 0x200b..0x200f || code in 0x202a..0x202e || code in 0x2066..0x2069 || code == 0xfeff
    }
}
