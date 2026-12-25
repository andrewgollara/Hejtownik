package pl.hejtownik.android.route

import java.io.File
import java.nio.file.Files

internal fun deleteTree(file: File) {
    if (!Files.isSymbolicLink(file.toPath()) && file.isDirectory) {
        file.listFiles().orEmpty().forEach { deleteTree(it) }
    }
    file.setWritable(true, true)
    file.delete()
}
