package pl.hejtownik.tor

import java.io.File
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class VendoredSourcesTest {
    private val module = File(checkNotNull(System.getProperty("user.dir")))
    private val javaRoot = File(module, "src/main/java")

    private fun sha256(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    private val upstream: Map<String, String> = File(module, "vendor/upstream.sha256").readLines().filter { it.isNotBlank() }.associate {
        val (hash, path) = it.split(" ", limit = 2).map(String::trim)
        path.removePrefix("*").removePrefix("./") to hash
    }

    @Test
    fun theVendoredFileSetIsExactlyTheRecordedOne() {
        val onDisk = javaRoot.walk().filter { it.isFile }.map { it.relativeTo(javaRoot).invariantSeparatorsPath }.toSet()
        assertEquals(upstream.keys, onDisk, "a vendored file was added or removed without updating vendor/upstream.sha256 and VENDORED.md")
    }

    @Test
    fun everyFileButTorServiceIsByteForByteUpstream() {
        val changed = upstream.filterKeys { it != "org/torproject/jni/TorService.java" }
            .filter { (path, hash) -> sha256(File(javaRoot, path)) != hash }.keys
        assertEquals(emptySet(), changed)
    }

    @Test
    fun torServiceDiffersFromUpstreamOnlyByTheTwoDocumentedChanges() {
        val text = File(javaRoot, "org/torproject/jni/TorService.java").readText()
        assertFalse(text.contains("loadLibrary"), "the vendored service must never load a library by name")
        assertEquals(1, Regex("TorNativeLibrary\\.requireLoaded\\(\\)").findAll(text).count())
        assertTrue(text.contains("new FileObserver(observeDir)"))
        assertFalse(text.contains("new FileObserver(new File("))

        val patch = File(module, "vendor/TorService.patch").readLines()
        val changedLines = patch.filter { (it.startsWith("+") || it.startsWith("-")) && !it.startsWith("+++") && !it.startsWith("---") }
        assertEquals(2, changedLines.count { it.startsWith("-") }, "removed lines: System.loadLibrary and the FileObserver(File) line")
        assertEquals(8, changedLines.count { it.startsWith("+") }, "added lines: the import, the comment and call of change 1, the comment, annotation and constructor of change 2")
    }

    @Test
    fun torServiceIsUpstreamPlusExactlyThePatch() {
        val vendored = File(javaRoot, "org/torproject/jni/TorService.java").readText().split("\n")
        val patch = File(module, "vendor/TorService.patch").readLines()
        val out = ArrayList<String>()
        var pos = 0
        var i = patch.indexOfFirst { it.startsWith("@@") }
        while (i in patch.indices && patch[i].startsWith("@@")) {
            val newStart = Regex("""\+(\d+)""").find(patch[i])!!.groupValues[1].toInt() - 1
            while (pos < newStart) out += vendored[pos++]
            i++
            while (i < patch.size && !patch[i].startsWith("@@")) {
                val line = patch[i]
                when {
                    line.startsWith(" ") -> { assertEquals(line.substring(1), vendored[pos]); out += vendored[pos++] }
                    line.startsWith("+") -> assertEquals(line.substring(1), vendored[pos++])
                    line.startsWith("-") -> out += line.substring(1)
                    line.isEmpty() -> { out += vendored[pos++] }
                }
                i++
            }
        }
        while (pos < vendored.size) out += vendored[pos++]
        val restored = out.joinToString("\n").toByteArray()
        val upstreamHash = upstream.getValue("org/torproject/jni/TorService.java")
        assertEquals(upstreamHash, MessageDigest.getInstance("SHA-256").digest(restored).joinToString("") { "%02x".format(it) })
    }
}
