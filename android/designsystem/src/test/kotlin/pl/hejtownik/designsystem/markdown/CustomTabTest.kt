package pl.hejtownik.designsystem.markdown

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CustomTabTest {

    private class RecordingContext(private val failWith: RuntimeException? = null) : ContextWrapper(null) {
        var started = 0
        override fun startActivity(intent: Intent) {
            started++
            failWith?.let { throw it }
        }
    }

    private val standIn: (String) -> Intent = { Intent() }

    @Test
    fun anHttpsAddressIsHandedToTheIntentBuilderOnceAndStarted() {
        val context = RecordingContext()
        var seen: String? = null
        assertTrue(context.startCustomTab("https://hejtostats.pl/rowerowyrownik/add") { url -> seen = url; Intent() })
        assertEquals("https://hejtostats.pl/rowerowyrownik/add", seen)
        assertEquals(1, context.started)
    }

    @Test
    fun onlyHttpsIsOpenedInATab() {
        for (url in listOf("http://hejtostats.pl/", "mailto:a@b.pl", "javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/a", "hejtostats.pl", "", " ", "https://evil@hejtostats.pl/")) {
            val context = RecordingContext()
            assertFalse(context.startCustomTab(url) { error("no intent may be built for $url") }, url)
            assertEquals(0, context.started, url)
        }
    }

    @Test
    fun aDeviceWithNoBrowserIsNotACrash() {
        assertFalse(RecordingContext(ActivityNotFoundException("no browser")).startCustomTab("https://hejtostats.pl/", standIn))
        assertFalse(RecordingContext(SecurityException("not allowed")).startCustomTab("https://hejtostats.pl/", standIn))
    }
}
