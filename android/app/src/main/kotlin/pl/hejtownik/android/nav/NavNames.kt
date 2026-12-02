package pl.hejtownik.android.nav

private const val MAX_NAME_LENGTH = 64

internal fun cleanUsernameOrNull(raw: String): String? {
    val name = raw.trim().removePrefix("@")
    if (name.isEmpty() || name.length > MAX_NAME_LENGTH || name.all { it == '.' }) return null
    return name.takeIf { text -> text.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '.' || it == '_' || it == '-' } }
}

internal fun cleanTagNameOrNull(raw: String): String? {
    val name = raw.trim().trimStart('#').trim()
    if (name.isEmpty() || name.length > MAX_NAME_LENGTH) return null
    return name.takeIf { text -> text.all { it.isLetterOrDigit() || it == '_' || it == '-' } }
}

private const val MAX_SLUG_LENGTH = 200

internal fun cleanPostSlugOrNull(raw: String): String? {
    if (raw.isEmpty() || raw.length > MAX_SLUG_LENGTH || raw == "." || raw == "..") return null
    return raw.takeIf { slug -> slug.all { it.isLetterOrDigit() || it in "-_.~" } }
}
