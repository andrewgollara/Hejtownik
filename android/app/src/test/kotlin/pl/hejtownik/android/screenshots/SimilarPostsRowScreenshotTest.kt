package pl.hejtownik.android.screenshots

import android.app.Application
import androidx.compose.material3.Surface
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.detail.SimilarPostUi
import pl.hejtownik.android.ui.detail.SimilarPostsRow
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.ThemeMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SimilarPostsRowScreenshotTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    @Before
    fun noNetwork() {
        val offline = object : Interceptor {
            override suspend fun intercept(chain: Interceptor.Chain): ImageResult = ErrorResult(image = null, request = chain.request, throwable = RuntimeException("offline"))
        }
        SingletonImageLoader.setUnsafe(ImageLoader.Builder(ApplicationProvider.getApplicationContext()).components { add(offline) }.build())
    }

    private fun card(n: Int, withPicture: Boolean) = SimilarPostUi(
        slug = "post-$n",
        title = if (n % 2 == 0) "Krótki tytuł $n" else "Dłuższy tytuł wpisu numer $n, który zajmuje kilka linii w małej karcie",
        communityName = "Społeczność $n",
        likeCount = n * 3,
        imageUrl = if (withPicture) "https://img.example/$n.jpg" else null,
    )

    private fun capture(name: String, items: List<SimilarPostUi>) {
        compose.setContent { HejtownikTheme(themeMode = ThemeMode.Light, dynamicColor = false) { Surface { SimilarPostsRow(items = items, onOpenPost = {}) } } }
        compose.waitForIdle()
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        compose.onRoot().shoot(name)
    }

    @Test
    fun textOnlyCards() = capture("similar-posts-text-only-light", List(6) { card(it, withPicture = false) })

    @Test
    fun mixedCards() = capture("similar-posts-mixed-light", listOf(card(0, false), card(1, true), card(2, false), card(3, false), card(4, true), card(5, false)))
}
