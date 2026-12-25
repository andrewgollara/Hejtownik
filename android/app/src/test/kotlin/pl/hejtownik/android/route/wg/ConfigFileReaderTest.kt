package pl.hejtownik.android.route.wg

import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ConfigFileReaderTest {

    @Test
    fun aSmallFileIsReadAsText() {
        val read = assertIs<ConfigFile.Text>(readConfigFile { ByteArrayInputStream("[Interface]\nzażółć".toByteArray()) })
        assertEquals("[Interface]\nzażółć", read.text)
    }

    @Test
    fun aFileBiggerThanAnyConfigurationCanBeIsTooBigAndOneAtTheLimitIsNot() {
        assertIs<ConfigFile.Text>(readConfigFile { ByteArrayInputStream(ByteArray(WgConfigParser.MAX_CHARS * 4) { '#'.code.toByte() }) })
        assertEquals(ConfigFile.TooBig, readConfigFile { ByteArrayInputStream(ByteArray(WgConfigParser.MAX_CHARS * 4 + 1) { '#'.code.toByte() }) })
    }

    @Test
    fun aStreamThatIsMissingOrThrowsIsUnreadableAndTheTextIsNotInTheAnswer() {
        assertEquals(ConfigFile.Unreadable, readConfigFile { null })
        assertEquals(ConfigFile.Unreadable, readConfigFile { throw SecurityException("no") })
        val broken = object : InputStream() {
            override fun read(): Int = throw IOException("SECRETMARKER")
        }
        assertEquals(ConfigFile.Unreadable, readConfigFile { broken })
        assertEquals("Text(redacted)", ConfigFile.Text("PrivateKey = x").toString())
    }

    @Test
    fun binaryGarbageIsJustTextTheValidatorRefuses() {
        val read = assertIs<ConfigFile.Text>(readConfigFile { ByteArrayInputStream(byteArrayOf(0, -1, -2, 7)) })
        assertIs<WgParse.Rejected>(WgConfigParser.parse(read.text))
    }
}
