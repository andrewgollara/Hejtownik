package pl.hejtownik.designsystem.text

import pl.hejtownik.designsystem.markdown.repairCutEmojiShortcode
import pl.hejtownik.designsystem.markdown.replaceEmojiShortcodes

fun cleanExcerpt(raw: String): String = repairCutEmojiShortcode(replaceEmojiShortcodes(stripInvisibleChars(decodeBasicHtmlEntities(raw))))

fun stripInvisibleChars(text: String): String = text.filterNot { it in InvisibleChars }

private val InvisibleChars = setOf('\uFEFF', '\u200B', '\u2060')

private val Entity = Regex("""&(?:#(\d{1,7})|#[xX]([0-9a-fA-F]{1,6})|([a-zA-Z]{2,8}));""")

private val NamedEntities = mapOf(
    "amp" to '&'.code,
    "lt" to '<'.code,
    "gt" to '>'.code,
    "quot" to '"'.code,
    "apos" to '\''.code,
    "nbsp" to 0x00A0,
    "hellip" to 0x2026,
    "ndash" to 0x2013,
    "mdash" to 0x2014,
    "bdquo" to 0x201E,
    "ldquo" to 0x201C,
    "rdquo" to 0x201D,
    "laquo" to 0x00AB,
    "raquo" to 0x00BB,
)

fun decodeBasicHtmlEntities(text: String): String {
    if ('&' !in text) return text
    return Entity.replace(text) { match ->
        val (decimal, hex, name) = match.destructured
        val codePoint = when {
            decimal.isNotEmpty() -> decimal.toIntOrNull()
            hex.isNotEmpty() -> hex.toIntOrNull(16)
            else -> NamedEntities[name]
        }
        if (codePoint != null && isDecodable(codePoint)) String(Character.toChars(codePoint)) else match.value
    }
}

private fun isDecodable(codePoint: Int): Boolean =
    codePoint in 1..Character.MAX_CODE_POINT && codePoint !in Character.MIN_SURROGATE.code..Character.MAX_SURROGATE.code
