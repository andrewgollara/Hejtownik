package pl.hejtownik.android.screenshots

import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.robolectric.Shadows.shadowOf

internal const val GoldenDir = "src/test/screenshots"

private const val MaxTakes = 60
private const val TakePauseMillis = 50L

private val roborazziActive: Boolean = listOf("roborazzi.test.record", "roborazzi.test.compare", "roborazzi.test.verify")
    .any { System.getProperty(it)?.toBoolean() == true }

internal fun SemanticsNodeInteraction.shoot(name: String) {
    if (!roborazziActive) return


    try {
        waitUntilDrawn(name)
    } catch (_: AssertionError) {
        runCatching { File("build/screenshot-settle.txt").appendText("$name: not probed (several roots)\n") }
    }
    captureRoboImage(
        filePath = "$GoldenDir/$name.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f)),
    )
}

internal fun SemanticsNodeInteraction.waitUntilDrawn(name: String) {
    var previous: Bitmap? = null
    var current = captureToImage().asAndroidBitmap()
    var takes = 1
    while (takes < MaxTakes) {
        val before = previous
        if (before != null && !current.isFlat() && current.sameAs(before)) break
        previous = current


        redraw()
        Thread.sleep(TakePauseMillis)
        current = captureToImage().asAndroidBitmap()
        takes++
    }
    if (takes > 2) {
        val verdict = if (takes >= MaxTakes) "NEVER SETTLED (flat=${current.isFlat()}, pixel0=${Integer.toHexString(current.getPixel(0, 0))})" else "settled"
        runCatching {
            File("build/screenshot-settle.txt").apply { parentFile?.mkdirs() }.appendText("$name: $verdict after $takes takes\n")
        }
    }
}

private fun SemanticsNodeInteraction.redraw() {
    val view = fetchSemanticsNode().root as? View
    view?.invalidate()
    view?.rootView?.invalidate()
    shadowOf(Looper.getMainLooper()).idle()
}

private fun Bitmap.isFlat(): Boolean {
    val band = 64
    val row = IntArray(width * band)
    var first = 0
    var y = 0
    while (y < height) {
        val rows = minOf(band, height - y)
        getPixels(row, 0, width, 0, y, width, rows)
        if (y == 0) first = row[0]
        for (i in 0 until width * rows) if (row[i] != first) return false
        y += rows
    }
    return true
}
