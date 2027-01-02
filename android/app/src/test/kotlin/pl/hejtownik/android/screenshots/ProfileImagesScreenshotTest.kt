package pl.hejtownik.android.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onRoot
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.profileimages.FitMode
import pl.hejtownik.android.profileimages.FittedImage
import pl.hejtownik.android.profileimages.ProfileImageFailure
import pl.hejtownik.android.profileimages.ProfileImageKind
import pl.hejtownik.android.profileimages.ProfileImageProblem
import pl.hejtownik.android.profileimages.ProfileImageStage
import pl.hejtownik.android.profileimages.ProfileImagesState
import pl.hejtownik.android.ui.profileimages.ProfileImagesContent
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class ProfileImagesScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private var locale: Locale? = null
    private var zone: TimeZone? = null

    @Before
    fun fixTheLanguage() {
        locale = Locale.getDefault()
        zone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Locale.setDefault(Locale.forLanguageTag("pl-PL"))
    }

    @After
    fun restore() {
        locale?.let { Locale.setDefault(it) }
        zone?.let { TimeZone.setDefault(it) }
    }

    private fun capture(name: String, content: @Composable () -> Unit) {
        var mode by mutableStateOf(ThemeMode.Light)
        compose.setContent {
            HejtownikTheme(themeMode = mode, dynamicColor = false) {
                Surface(color = MaterialTheme.colorScheme.background) { content() }
            }
        }
        for (shown in listOf(ThemeMode.Light, ThemeMode.Dark)) {
            mode = shown
            compose.waitForIdle()
            repeat(2) { compose.mainClock.advanceTimeByFrame() }
            compose.onRoot().shoot("profile-images-$name-${if (shown == ThemeMode.Dark) "dark" else "light"}")
        }
    }

    private fun picture(width: Int, height: Int): FittedImage {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(250, 160, 60))
        val paint = Paint().apply { color = Color.rgb(60, 90, 160) }
        canvas.drawCircle(width * 0.3f, height * 0.5f, height * 0.3f, paint)
        paint.color = Color.rgb(250, 240, 220)
        canvas.drawRect(width * 0.55f, height * 0.25f, width * 0.85f, height * 0.75f, paint)
        val out = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FittedImage(out.toByteArray(), "a.png", "image/png", width, height)
    }

    private fun screen(state: ProfileImagesState): @Composable () -> Unit = {
        ProfileImagesContent(
            state = state,
            onSelectKind = {},
            onSelectMode = {},
            onPick = {},
            onSave = {},
            onDiscard = {},
            onDismissProblem = {},
            onBack = {},
        )
    }

    @Test
    fun noPictureYet() = capture("empty", screen(ProfileImagesState()))

    @Test
    fun anAvatarPreview() = capture(
        "avatar",
        screen(ProfileImagesState(stage = ProfileImageStage.Preview, preview = picture(256, 256))),
    )

    @Test
    fun aBannerFittedWhole() = capture(
        "banner",
        screen(ProfileImagesState(kind = ProfileImageKind.Banner, mode = FitMode.Whole, stage = ProfileImageStage.Preview, preview = picture(600, 200))),
    )

    @Test
    fun aUserbarBeingSaved() = capture(
        "userbar-saving",
        screen(ProfileImagesState(kind = ProfileImageKind.Userbar, stage = ProfileImageStage.Uploading, preview = picture(500, 100))),
    )

    @Test
    fun theServerRefusedThePicture() = capture(
        "refused",
        screen(
            ProfileImagesState(
                stage = ProfileImageStage.Preview,
                preview = picture(256, 256),
                problem = ProfileImageProblem(ProfileImageFailure.Rejected, "Obraz jest za duży"),
            ),
        ),
    )

    @Test
    fun savedTheNewPicture() = capture(
        "saved",
        screen(ProfileImagesState(stage = ProfileImageStage.Saved, preview = picture(256, 256))),
    )
}
