package pl.hejtownik.android.messages

import pl.hejtownik.designsystem.text.stripInvisibleChars

class PreparedText(val text: String, val full: String?) {
    val truncated: Boolean get() = full != null
    private val length: Int get() = text.length

    override fun toString(): String = "PreparedText(length=$length, truncated=$truncated)"
    override fun equals(other: Any?): Boolean = other is PreparedText && other.text == text && other.full == full
    override fun hashCode(): Int = 31 * text.hashCode() + (full?.hashCode() ?: 0)
}

object MessageText {
    const val RENDER_CAP = 10_000
    const val FULL_CAP = 30_000
    private const val SCAN_CAP = FULL_CAP + 2_000

    private val BidiControls: Set<Char> = setOf(
        '\u061C', '\u200E', '\u200F', '\u202A', '\u202B', '\u202C', '\u202D', '\u202E', '\u2066', '\u2067', '\u2068', '\u2069',
    )

    fun prepare(raw: String): PreparedText {
        val cleaned = clean(raw.take(SCAN_CAP)).replace("![", "[")
        if (cleaned.length <= RENDER_CAP) return PreparedText(cleaned, null)
        return PreparedText(cleaned.safeTake(RENDER_CAP), cleaned.safeTake(FULL_CAP))
    }

    fun inline(raw: String, max: Int): String {
        val flat = clean(raw.take(SCAN_CAP)).replace(Blanks, " ").trim()
        return if (flat.length <= max) flat else flat.safeTake(max - 1).trimEnd() + "…"
    }

    private val Blanks = Regex("""\s+""")

    private fun clean(raw: String): String {
        val text = stripInvisibleChars(raw.replace("\r\n", "\n").replace('\r', '\n'))
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (cp <= 0xFFFF && cp.toChar() in BidiControls) continue
            if (Character.isISOControl(cp) && cp != '\n'.code && cp != '\t'.code) continue

            if (Character.getType(cp) == Character.FORMAT.toInt() && cp != ZWNJ && cp != ZWJ) continue
            out.appendCodePoint(cp)
        }
        return out.toString()
    }

    private const val ZWNJ = 0x200C
    private const val ZWJ = 0x200D

    private fun String.safeTake(n: Int): String {
        if (n >= length) return this
        val end = if (n > 0 && this[n - 1].isHighSurrogate() && this[n].isLowSurrogate()) n - 1 else n
        return substring(0, end)
    }
}
