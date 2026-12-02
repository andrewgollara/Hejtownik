package pl.hejtownik.android.feed

internal const val MAX_TAG_LENGTH = 64

internal fun stripLeadingHashes(raw: String): String {
    var text = raw.trim()
    while (text.startsWith("#")) text = text.removePrefix("#").trimStart()
    return text
}

internal fun normalizeTag(raw: String): String? {
    val tag = stripLeadingHashes(raw)
    if (tag.isEmpty() || tag.length > MAX_TAG_LENGTH) return null
    return tag.takeIf { text -> text.all { it.isLetterOrDigit() || it == '_' } }
}
