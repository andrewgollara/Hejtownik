package pl.hejtownik.android.settings

const val LORE_GUIDE_ASSET = "lore-guide.pl.md"

sealed interface LoreBlock {

    data class Title(val text: String) : LoreBlock

    data class Category(val text: String) : LoreBlock

    data class Entry(val text: String) : LoreBlock

    data class Body(val markdown: String) : LoreBlock

    data class Callout(val markdown: String) : LoreBlock

    data class Note(val text: String) : LoreBlock

    data class Source(val text: String) : LoreBlock

    data class Sources(val text: String) : LoreBlock
}

private const val CalloutLabel = "**Ciekawostka:**"
private const val NoteLabel = "**Informacja:**"
private const val SourceLabel = "Źródło:"
private const val SourcesLabel = "Źródła"

fun parseLoreGuide(text: String): List<LoreBlock> =
    text.replace("\r\n", "\n").replace('\r', '\n')
        .split(Regex("\n[ \t]*\n"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { block ->
            when {
                block.startsWith("### ") -> LoreBlock.Entry(block.removePrefix("### ").trim())
                block.startsWith("## ") -> LoreBlock.Category(block.removePrefix("## ").trim())
                block.startsWith("# ") -> LoreBlock.Title(block.removePrefix("# ").trim())
                block.startsWith(CalloutLabel) -> LoreBlock.Callout(block.removePrefix(CalloutLabel).trim())
                block.startsWith(NoteLabel) -> LoreBlock.Note(block.removePrefix(NoteLabel).trim())
                block.startsWith(SourceLabel) -> LoreBlock.Source(block)
                block.startsWith(SourcesLabel) -> LoreBlock.Sources(block)
                else -> LoreBlock.Body(block)
            }
        }

data class LoreEntry(val title: String, val blocks: List<LoreBlock>, val note: String? = null) {

    internal val searchWords: Set<String> by lazy {
        val text = buildString {
            append(title)
            note?.let {
                append('\n')
                append(it)
            }
            for (block in blocks) {
                append('\n')
                append(
                    when (block) {
                        is LoreBlock.Body -> block.markdown
                        is LoreBlock.Callout -> block.markdown
                        else -> ""
                    },
                )
            }
        }
        searchTokens(stripMarkdownMarks(text)).toSet()
    }

    fun matches(queryWords: List<String>, category: String = ""): Boolean {
        if (queryWords.isEmpty()) return false
        val categoryWords = searchTokens(category)
        return queryWords.all { word ->
            val stem = stemOf(word)
            searchWords.any { it.startsWith(stem) } || categoryWords.any { it.startsWith(stem) }
        }
    }
}

data class LoreCategory(val name: String, val entries: List<LoreEntry>)

data class LoreLibrary(
    val title: String,
    val intro: List<LoreBlock>,
    val categories: List<LoreCategory>,
    val closing: LoreBlock.Sources?,
    val introNote: String? = null,
) {

    fun search(query: String): List<LoreCategory> {
        if (query.isBlank()) return categories
        val words = searchQueryWords(query)
        return categories.mapNotNull { category ->
            category.entries.filter { it.matches(words, category.name) }.takeIf { it.isNotEmpty() }
                ?.let { LoreCategory(category.name, it) }
        }
    }
}

fun foldForSearch(text: String): String =
    java.text.Normalizer.normalize(text.lowercase(java.util.Locale.ROOT).replace('ł', 'l'), java.text.Normalizer.Form.NFD)
        .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }

private val NotAWordCharacter = Regex("""[^\p{L}\p{N}]+""")
private val MarkdownMarks = Regex("""(?m)^\s*[-*+]\s+|[*_`#>\[\]()]""")

private fun stripMarkdownMarks(markdown: String): String = markdown.replace(MarkdownMarks, " ")

private fun searchTokens(text: String): List<String> = foldForSearch(text).split(NotAWordCharacter).filter { it.isNotEmpty() }

fun searchQueryWords(query: String): List<String> = searchTokens(query)

internal fun stemOf(word: String): String = if (word.length <= 4) word else word.dropLast(minOf(2, word.length - 4))

fun buildLoreLibrary(blocks: List<LoreBlock>): LoreLibrary {
    var title = ""
    val intro = mutableListOf<LoreBlock>()
    var introNote: String? = null
    val categories = mutableListOf<LoreCategory>()
    var closing: LoreBlock.Sources? = null
    var categoryName: String? = null
    var entries = mutableListOf<LoreEntry>()
    var entryTitle: String? = null
    var entryBlocks = mutableListOf<LoreBlock>()
    var entryNote: String? = null

    fun closeEntry() {
        entryTitle?.let { entries += LoreEntry(it, entryBlocks.toList(), entryNote) }
        entryTitle = null
        entryBlocks = mutableListOf()
        entryNote = null
    }

    fun closeCategory() {
        closeEntry()
        categoryName?.let { categories += LoreCategory(it, entries.toList()) }
        categoryName = null
        entries = mutableListOf()
    }

    for (block in blocks) {
        when (block) {
            is LoreBlock.Title -> title = block.text
            is LoreBlock.Category -> {
                closeCategory()
                categoryName = block.text
            }
            is LoreBlock.Entry -> {
                closeEntry()
                entryTitle = block.text
            }
            is LoreBlock.Sources -> {
                closeCategory()
                closing = block
            }
            is LoreBlock.Note -> when {
                entryTitle != null -> entryNote = block.text
                categoryName == null -> introNote = block.text

            }
            else -> when {
                entryTitle != null -> entryBlocks += block
                categoryName == null -> intro += block

            }
        }
    }
    closeCategory()
    return LoreLibrary(title, intro, categories, closing, introNote)
}
