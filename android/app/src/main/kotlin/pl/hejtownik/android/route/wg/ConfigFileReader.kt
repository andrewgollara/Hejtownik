package pl.hejtownik.android.route.wg

import java.io.InputStream

sealed interface ConfigFile {
    class Text(val text: String) : ConfigFile {
        override fun toString(): String = "Text(redacted)"
    }

    data object TooBig : ConfigFile

    data object Unreadable : ConfigFile
}

fun readConfigFile(open: () -> InputStream?): ConfigFile {
    val limit = WgConfigParser.MAX_CHARS * 4
    return try {
        val stream = open() ?: return ConfigFile.Unreadable
        stream.use {

            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(4096)
            while (buffer.size() <= limit) {
                val read = it.read(chunk, 0, minOf(chunk.size, limit + 1 - buffer.size()))
                if (read < 0) break
                buffer.write(chunk, 0, read)
            }
            if (buffer.size() > limit) ConfigFile.TooBig else ConfigFile.Text(buffer.toString(Charsets.UTF_8.name()))
        }
    } catch (_: Exception) {
        ConfigFile.Unreadable
    }
}
