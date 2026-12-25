package pl.hejtownik.tor

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

sealed interface TorModuleInstall {
    data class Installed(val file: File) : TorModuleInstall

    data object WrongLength : TorModuleInstall

    data object TooManyBytes : TorModuleInstall

    data object WrongDigest : TorModuleInstall

    data object Cancelled : TorModuleInstall

    data class Failed(val cause: IOException) : TorModuleInstall
}

enum class TorModuleCheck { Ok, Missing, WrongLength, WrongDigest }

class TorModuleStore(val root: File, val moduleVersion: String) {
    init {
        require(VERSION.matches(moduleVersion)) { "not a module version usable as a directory name: '$moduleVersion'" }
    }

    val moduleDir: File get() = File(root, moduleVersion)
    val libraryFile: File get() = File(moduleDir, LIBRARY_NAME)

    fun install(pin: TorModulePin, source: InputStream, cancelled: () -> Boolean = { false }): TorModuleInstall = synchronized(INSTALL_LOCK) {
        val dir = moduleDir
        var part: File? = null
        try {
            if (!(dir.isDirectory || dir.mkdirs()) || !dir.isDirectory) return TorModuleInstall.Failed(IOException("cannot create $dir"))
            clearStaleTempFiles(dir)

            val temp = File.createTempFile("$LIBRARY_NAME.", ".part", dir).also { part = it }
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            java.io.FileOutputStream(temp).use { out ->
                if (!markReadOnly(temp)) return TorModuleInstall.Failed(IOException("cannot mark the temp file read-only"))
                val buffer = ByteArray(CHUNK)
                while (true) {
                    if (cancelled()) return TorModuleInstall.Cancelled
                    val n = source.read(buffer, 0, buffer.size)
                    if (n < 0) break
                    total += n
                    if (total > pin.size) return TorModuleInstall.TooManyBytes
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
                out.flush()
                out.fd.sync()
            }
            if (total != pin.size) return TorModuleInstall.WrongLength
            if (digest.digest().toHex() != pin.sha256) return TorModuleInstall.WrongDigest

            when (checkFile(temp, pin)) {
                TorModuleCheck.Ok -> Unit
                TorModuleCheck.WrongLength -> return TorModuleInstall.WrongLength
                else -> return TorModuleInstall.WrongDigest
            }


            try {
                Files.move(temp.toPath(), libraryFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: AtomicMoveNotSupportedException) {
                throw IOException("atomic rename is not available here", e)
            } catch (e: IOException) {
                if (!libraryFile.exists()) throw e
                deleteForce(libraryFile)
                Files.move(temp.toPath(), libraryFile.toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            if (!markReadOnly(libraryFile)) {
                deleteForce(libraryFile)
                return TorModuleInstall.Failed(IOException("the installed file could not be kept read-only"))
            }
            return TorModuleInstall.Installed(libraryFile)
        } catch (e: IOException) {
            return TorModuleInstall.Failed(e)
        } finally {
            part?.let { deleteForce(it) }
        }
    }

    fun check(pin: TorModulePin): TorModuleCheck = checkFile(libraryFile, pin)

    fun remove(): Boolean {
        val dir = moduleDir
        if (!dir.exists()) return true
        dir.walkBottomUp().forEach { deleteForce(it) }
        return !dir.exists()
    }

    companion object {
        const val LIBRARY_NAME = "libtor.so"
        private const val CHUNK = 64 * 1024
        private val INSTALL_LOCK = Any()

        internal const val STALE_TEMP_MILLIS = 10L * 60 * 1000
        private val VERSION = Regex("[0-9A-Za-z][0-9A-Za-z._-]*")

        internal fun markReadOnly(file: File): Boolean {
            val r = file.setReadable(true, false)
            val w = file.setWritable(false, false)
            file.setExecutable(false, false)
            return r && w && !file.canWrite()
        }

        internal fun checkFile(file: File, pin: TorModulePin): TorModuleCheck {
            if (!file.isFile) return TorModuleCheck.Missing
            if (file.length() != pin.size) return TorModuleCheck.WrongLength
            return if (sha256Hex(file) == pin.sha256) TorModuleCheck.Ok else TorModuleCheck.WrongDigest
        }

        internal fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(CHUNK)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                }
            }
            return digest.digest().toHex()
        }

        private fun clearStaleTempFiles(dir: File) {
            val limit = System.currentTimeMillis() - STALE_TEMP_MILLIS
            dir.listFiles { f -> f.name.endsWith(".part") && f.lastModified() < limit }.orEmpty().forEach { deleteForce(it) }
        }

        private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

        private fun deleteForce(file: File) {
            if (!file.exists()) return
            file.setWritable(true, true)
            file.delete()
        }
    }
}
