package pl.hejtownik.android.screenshots

import androidx.compose.ui.test.SemanticsNodeInteraction
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage

internal const val GoldenDir = "src/test/screenshots"

internal fun SemanticsNodeInteraction.shoot(name: String) {
    captureRoboImage(
        filePath = "$GoldenDir/$name.png",
        roborazziOptions = RoborazziOptions(compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.01f)),
    )
}
