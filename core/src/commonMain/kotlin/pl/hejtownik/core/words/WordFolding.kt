package pl.hejtownik.core.words

object WordFolding {

    fun fold(text: String): String {
        val lower = text.lowercase()
        val out = StringBuilder(lower.length)
        for (c in lower) {
            when {
                c in '\u0300'..'\u036f' -> Unit
                else -> out.append(plain(c))
            }
        }
        return out.toString()
    }

    private fun plain(c: Char): Char = when (c) {
        'ą' -> 'a'
        'ć' -> 'c'
        'ę' -> 'e'
        'ł' -> 'l'
        'ń' -> 'n'
        'ó' -> 'o'
        'ś' -> 's'
        'ź', 'ż' -> 'z'
        else -> c
    }
}
