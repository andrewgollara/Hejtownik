package pl.hejtownik.android.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SniffImageMimeTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
    private fun ascii(text: String, vararg tail: Int) = text.map { it.code } .toIntArray().plus(tail).let { bytes(*it) }

    @Test
    fun theFourKindsAreRecognised() {
        assertEquals("image/jpeg", sniffImageMime(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0)))
        assertEquals("image/png", sniffImageMime(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0)))
        assertEquals("image/gif", sniffImageMime(ascii("GIF89a", 1, 0)))
        assertEquals("image/gif", sniffImageMime(ascii("GIF87a", 1, 0)))
        assertEquals("image/webp", sniffImageMime(ascii("RIFF", 0, 0, 0, 0) + ascii("WEBPVP8 ")))
    }

    @Test
    fun everythingElseIsRefused() {
        assertNull(sniffImageMime(ByteArray(0)))
        assertNull(sniffImageMime(bytes(0xFF, 0xD8)))
        assertNull(sniffImageMime(ascii("<svg xmlns=\"http://www.w3.org/2000/svg\"/>")))
        assertNull(sniffImageMime(ascii("RIFF", 0, 0, 0, 0) + ascii("WAVEfmt ")))
        assertNull(sniffImageMime(bytes(0, 0, 0, 0x18) + ascii("ftypheic")))
        assertNull(sniffImageMime(ascii("%PDF-1.7")))
        assertNull(sniffImageMime(ascii("MZ")))
    }
}
