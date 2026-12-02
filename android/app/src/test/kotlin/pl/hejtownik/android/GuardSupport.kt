package pl.hejtownik.android

internal fun stripKotlinComments(source: String): String {
    val out = StringBuilder(source.length)
    var i = 0
    val n = source.length
    while (i < n) {
        val c = source[i]
        when {
            source.startsWith("\"\"\"", i) -> {
                val end = source.indexOf("\"\"\"", i + 3)
                val stop = if (end < 0) n else end + 3
                out.append(source, i, stop)
                i = stop
            }
            c == '"' || c == '\'' -> {
                out.append(c)
                i++
                while (i < n && source[i] != c) {
                    if (source[i] == '\\' && i + 1 < n) {
                        out.append(source[i])
                        i++
                    }
                    out.append(source[i])
                    i++
                }
                if (i < n) {
                    out.append(c)
                    i++
                }
            }
            source.startsWith("//", i) -> {
                while (i < n && source[i] != '\n') i++
            }
            source.startsWith("/*", i) -> {
                var depth = 1
                i += 2
                while (i < n && depth > 0) {
                    when {
                        source.startsWith("/*", i) -> {
                            depth++
                            i += 2
                        }
                        source.startsWith("*/", i) -> {
                            depth--
                            i += 2
                        }
                        else -> {
                            if (source[i] == '\n') out.append('\n')
                            i++
                        }
                    }
                }
                out.append(' ')
            }
            else -> {
                out.append(c)
                i++
            }
        }
    }
    return out.toString()
}
