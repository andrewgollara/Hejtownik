package pl.hejtownik.designsystem.text

private val Spoiler = Regex("""\|\|(?=\S)[^\n]{1,2000}?(?<=\S)\|\|""")
private val Image = Regex("""!\[[^\]\n]{0,300}]\([^)\n]{0,2000}\)""")
private val Link = Regex("""\[((?:\\.|[^\]\\\n]){0,300})]\([^)\n]{0,2000}\)""")
private val Heading = Regex("""(?m)^ {0,3}#{1,6}[ \t]+""")
private val Emphasis = Regex("""(\*\*|__|~~)(?=\S)(.{1,2000}?)(?<=\S)\1""")
private val Escaped = Regex("""\\([!-/:-@\[-`{-~])""")

fun quotableText(markdown: String, spoilerLabel: String): String {
    var text = markdown.replace("\r\n", "\n").replace('\r', '\n')
    if ('|' in text) text = Spoiler.replace(text) { spoilerLabel }
    if ('[' in text) {
        text = Image.replace(text, "")
        text = Link.replace(text) { it.groupValues[1] }
    }
    if ('#' in text) text = Heading.replace(text, "")
    if ('*' in text || '_' in text || '~' in text) text = Emphasis.replace(text) { it.groupValues[2] }
    if ('\\' in text) text = Escaped.replace(text) { it.groupValues[1] }
    return text.trim()
}
