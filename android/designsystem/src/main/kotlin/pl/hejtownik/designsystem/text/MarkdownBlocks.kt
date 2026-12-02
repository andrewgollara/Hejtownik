package pl.hejtownik.designsystem.text

import pl.hejtownik.designsystem.markdown.ListItemLine

const val DEFAULT_BLOCK_CHARS = 1_500

const val DEFAULT_PARAGRAPH_CHARS = 6_000

fun splitMarkdownBlocks(
    markdown: String,
    maxChars: Int = DEFAULT_BLOCK_CHARS,
    maxParagraphChars: Int = DEFAULT_PARAGRAPH_CHARS,
): List<String> {
    require(maxChars > 0 && maxParagraphChars > 0) { "limits must be positive" }
    if (markdown.isBlank()) return emptyList()
    val paragraphs = splitParagraphs(markdown.replace("\r\n", "\n").replace('\r', '\n'))
    val blocks = ArrayList<String>()
    val current = StringBuilder()
    fun flush() {
        if (current.isNotEmpty()) {
            blocks += current.toString()
            current.clear()
        }
    }
    for (paragraph in paragraphs) {
        val pieces = if (paragraph.fenced) listOf(paragraph.text) else cutLongParagraph(paragraph.text, maxParagraphChars)
        for ((index, piece) in pieces.withIndex()) {

            val emptyBefore = index == 0 && paragraph.blankRun && (blocks.isNotEmpty() || current.isNotEmpty())
            if (current.isNotEmpty() && current.length + 2 + piece.length + (if (emptyBefore) 2 + NBSP.length else 0) > maxChars) flush()
            if (current.isNotEmpty()) {
                current.append(if (emptyBefore) "\n\n\n\n" else "\n\n")
            } else if (emptyBefore) {
                current.append(NBSP).append("\n\n")
            }
            current.append(piece)
        }
    }
    flush()
    return blocks
}

private class Paragraph(val text: String, val fenced: Boolean, val blankRun: Boolean)

private const val NBSP = "\u00A0"

private val FenceStart = Regex("""^ {0,3}(?:(`{3,})[^`]*|(~{3,}).*)$""")

private fun splitParagraphs(text: String): List<Paragraph> {
    val paragraphs = ArrayList<Paragraph>()
    val lines = ArrayList<String>()
    var fence: String? = null
    var fencedParagraph = false
    var blanks = 0
    var blanksBefore = 0
    var afterListItem = false
    fun flush() {
        if (lines.isNotEmpty()) {
            paragraphs += Paragraph(lines.joinToString("\n"), fencedParagraph, blankRun = blanksBefore >= 2)
            lines.clear()
            fencedParagraph = false
        }
    }
    fun add(line: String) {
        if (lines.isEmpty()) {
            blanksBefore = blanks
            blanks = 0
        }
        lines += line
    }
    for (line in text.split('\n')) {
        val open = fence
        if (open == null) {
            val start = FenceStart.find(line)
            if (start != null) {

                flush()
                fence = start.groupValues[1].ifEmpty { start.groupValues[2] }
                fencedParagraph = true
                add(line)
            } else if (line.all { it == ' ' || it == '\t' }) {
                flush()

                if (!(line.isNotEmpty() && afterListItem)) {
                    blanks++
                    afterListItem = false
                }
            } else {
                add(line)
                afterListItem = ListItemLine.containsMatchIn(line)
            }
        } else {
            add(line)
            val trimmed = line.trim()

            if (trimmed.isNotEmpty() && trimmed.all { it == open[0] } && trimmed.length >= open.length) {
                fence = null
                flush()
            }
        }
    }
    flush()
    return paragraphs
}

private fun cutLongParagraph(text: String, limit: Int): List<String> {
    if (text.length <= limit) return listOf(text)
    val pieces = ArrayList<String>()
    var start = 0
    while (text.length - start > limit) {
        val window = start + limit

        var cut = -1
        for (i in window downTo start + 1) {
            if (text[i].isWhitespace()) {
                cut = i
                break
            }
        }
        if (cut < 0) {
            pieces += text.substring(start, window)
            start = window
        } else {
            pieces += text.substring(start, cut)
            start = cut + 1
        }
    }
    pieces += text.substring(start)
    return pieces
}
