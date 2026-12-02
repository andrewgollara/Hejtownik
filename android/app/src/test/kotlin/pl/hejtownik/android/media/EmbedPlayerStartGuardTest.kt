package pl.hejtownik.android.media

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class EmbedPlayerStartGuardTest {
    private val source = File(checkNotNull(System.getProperty("user.dir")), "src/main/kotlin/pl/hejtownik/android/ui/media/EmbedPlayer.kt").readText()

    @Test
    fun aFailedStartGivesTheCountBackAndDestroysTheHalfBuiltWebView() {
        val factory = source.substringAfter("factory = { context ->").substringBefore("onRelease")
        assertTrue("liveEmbeds.opened()" in factory)
        val handler = factory.substringAfter("catch (e: RuntimeException)")
        assertTrue("if (counted) liveEmbeds.closed()" in handler, "the count is given back")
        assertTrue("view.destroy()" in handler && "stopLoading()" in handler, "the half-built web view is destroyed")
        assertTrue(factory.indexOf("counted = true") > factory.indexOf("liveEmbeds.opened()"), "counted only once opened() ran")
    }
}
