package pl.hejtownik.android.memorial

const val MEMORIAL_MAX_TEXTS = 50

const val MEMORIAL_TEXT_MAX_LENGTH = 80

object MemorialTexts {
    val Defaults: List<String> = listOf(
        "wpisujecie miasta...",
        "takim go zapamiętała...",
        "[*]",
        "dobry chłopak był i mało piłam...",
    )
}

enum class MemorialRefusal { Empty, Duplicate, TooMany }

sealed interface MemorialEdit {
    data class Done(val texts: List<String>) : MemorialEdit
    data class Refused(val reason: MemorialRefusal) : MemorialEdit
}

fun cleanMemorialText(raw: String): String? {
    val line = raw.trim().replace(Regex("""\s+"""), " ")
    if (line.isEmpty()) return null
    if (line.length <= MEMORIAL_TEXT_MAX_LENGTH) return line
    val cut = line.take(MEMORIAL_TEXT_MAX_LENGTH)

    return (if (cut.last().isHighSurrogate()) cut.dropLast(1) else cut).trimEnd()
}

fun List<String>.withAdded(raw: String): MemorialEdit {
    val text = cleanMemorialText(raw) ?: return MemorialEdit.Refused(MemorialRefusal.Empty)
    if (size >= MEMORIAL_MAX_TEXTS) return MemorialEdit.Refused(MemorialRefusal.TooMany)
    if (text in this) return MemorialEdit.Refused(MemorialRefusal.Duplicate)
    return MemorialEdit.Done(this + text)
}

fun List<String>.withEdited(index: Int, raw: String): MemorialEdit {
    if (index !in indices) return MemorialEdit.Done(this)
    val text = cleanMemorialText(raw) ?: return MemorialEdit.Refused(MemorialRefusal.Empty)
    if (text == this[index]) return MemorialEdit.Done(this)
    if (text in this) return MemorialEdit.Refused(MemorialRefusal.Duplicate)
    return MemorialEdit.Done(toMutableList().also { it[index] = text })
}

fun List<String>.withoutIndex(index: Int): List<String> = if (index in indices) filterIndexed { i, _ -> i != index } else this

fun encodeMemorialTexts(texts: List<String>): String = texts.joinToString("\n")

fun decodeMemorialTexts(stored: String?): List<String>? {
    if (stored == null) return null
    return stored.split('\n').mapNotNull { cleanMemorialText(it) }.distinct().take(MEMORIAL_MAX_TEXTS)
}
