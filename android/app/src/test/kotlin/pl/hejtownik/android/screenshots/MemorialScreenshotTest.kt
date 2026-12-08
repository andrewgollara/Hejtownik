package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.android.memorial.MemorialTexts
import pl.hejtownik.android.memorial.memorialSprites
import pl.hejtownik.android.ui.profile.MemorialCanvas
import pl.hejtownik.android.ui.profile.ProfileHeader
import pl.hejtownik.android.ui.profile.buildMemorialScene
import pl.hejtownik.android.ui.profile.obituaryLook
import pl.hejtownik.android.ui.profile.previewProfile
import pl.hejtownik.core.model.UserStatus
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode
import kotlin.random.Random

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class MemorialScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    @Composable
    private fun DeletedProfile() {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
            ProfileHeader(
                profile = previewProfile().copy(status = UserStatus.Deleted),
                relation = RelationState(),
                isOwn = false,
                onFollowToggle = {},
                onBlockToggle = {},
                modifier = Modifier.obituaryLook(),
            )
            val measurer = rememberTextMeasurer()
            val style = MaterialTheme.typography.bodyMedium
            val density = LocalDensity.current
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val area = IntSize(constraints.maxWidth, constraints.maxHeight)
                val scene = remember(area) {
                    buildMemorialScene(memorialSprites(MemorialTexts.Defaults, Random(106)), area, measurer, style, density.density, density.fontScale)
                        .also { repeat(40) { _ -> it.step(0.25f) } }
                }
                MemorialCanvas(scene)
            }
        }
    }

    private fun capture(mode: ThemeMode) {
        compose.setContent { HejtownikTheme(themeMode = mode, dynamicColor = false) { Surface { DeletedProfile() } } }
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot("profile-deleted-${if (mode == ThemeMode.Dark) "dark" else "light"}")
    }

    @Test
    fun deletedProfileLight() = capture(ThemeMode.Light)

    @Test
    fun deletedProfileDark() = capture(ThemeMode.Dark)
}
