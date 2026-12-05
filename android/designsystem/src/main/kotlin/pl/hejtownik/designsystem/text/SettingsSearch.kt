package pl.hejtownik.designsystem.text

import java.text.Normalizer
import java.util.Locale

object SettingsSearch {
    private val combiningMarks = Regex("""\p{M}+""")

    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(combiningMarks, "")
            .replace('ł', 'l')
            .replace('đ', 'd')
            .replace('ø', 'o')

    fun words(query: String): List<String> = normalize(query).split(' ', '\t', '\n').filter { it.isNotEmpty() }

    fun matches(query: String, vararg fields: String?): Boolean {
        val words = words(query)
        if (words.isEmpty()) return true
        val haystack = normalize(fields.filterNotNull().joinToString(" "))
        return words.all { it in haystack }
    }
}
