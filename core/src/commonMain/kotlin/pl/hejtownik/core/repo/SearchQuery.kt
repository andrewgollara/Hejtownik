package pl.hejtownik.core.repo

internal fun escapeSearchWildcards(text: String): String =
    text.replace("\\", "\\\\").replace("_", "\\_").replace("%", "\\%")
