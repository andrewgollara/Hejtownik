package pl.hejtownik.android.mute

import java.text.Normalizer
import java.util.Locale

sealed interface MuteAdd {
    data class Added(val entry: String) : MuteAdd
    data object Invalid : MuteAdd
    data object TooShort : MuteAdd
    data object TooLong : MuteAdd
    data object Duplicate : MuteAdd
    data object ListFull : MuteAdd
}

object MuteEntries {
    const val MAX_ENTRIES = 100
    const val MIN_LENGTH = 2
    const val MAX_LENGTH = 40

    fun add(existing: List<String>, raw: String): MuteAdd {
        val cleaned = clean(raw)
        if (cleaned !is MuteAdd.Added) return cleaned
        val key = fold(cleaned.entry)
        if (existing.any { fold(it) == key }) return MuteAdd.Duplicate
        if (existing.size >= MAX_ENTRIES) return MuteAdd.ListFull
        return cleaned
    }

    fun isTag(entry: String): Boolean = entry.startsWith('#')

    fun encode(entries: List<String>): String = entries.joinToString("\n")

    fun decode(stored: String?): List<String> {
        val kept = ArrayList<String>()
        val keys = HashSet<String>()
        for (line in stored.orEmpty().lineSequence()) {
            val cleaned = clean(line) as? MuteAdd.Added ?: continue
            if (keys.add(fold(cleaned.entry))) kept += cleaned.entry
            if (kept.size >= MAX_ENTRIES) break
        }
        return kept
    }

    private fun clean(raw: String): MuteAdd {
        val visible = buildString {
            for (ch in raw) {
                when {
                    ch.isWhitespace() -> append(' ')
                    Character.isISOControl(ch) || Character.getType(ch) == Character.FORMAT.toInt() -> Unit
                    else -> append(ch)
                }
            }
        }
        val text = visible.trim().replace(Blanks, " ")
        val tag = text.startsWith('#')
        val body = if (tag) text.trimStart('#') else text
        if (tag && (body.isEmpty() || ' ' in body)) return MuteAdd.Invalid
        if (body.length < MIN_LENGTH) return if (body.isEmpty() || body.any { it.isLetterOrDigit() }) MuteAdd.TooShort else MuteAdd.Invalid
        if (body.length > MAX_LENGTH) return MuteAdd.TooLong
        if (body.none { it.isLetterOrDigit() }) return MuteAdd.Invalid
        return MuteAdd.Added(if (tag) "#$body" else body)
    }

    private val Blanks = Regex(" {2,}")
}

internal fun fold(text: String): String {
    val decomposed = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
    val out = StringBuilder(decomposed.length)
    for (ch in decomposed) {
        if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
        out.append(
            when (ch) {
                'ł' -> 'l'
                'đ' -> 'd'
                'ø' -> 'o'
                else -> ch
            },
        )
    }
    return out.toString()
}
