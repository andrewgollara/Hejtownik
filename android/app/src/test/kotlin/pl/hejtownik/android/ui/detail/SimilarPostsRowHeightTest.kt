package pl.hejtownik.android.ui.detail

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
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
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.android.detail.SimilarPostUi
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class SimilarPostsRowHeightTest {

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
        title = "Wpis numer $n o czymś dość długim, żeby zająć kilka linii tytułu w małej karcie",
        communityName = "Społeczność $n",
        likeCount = n,
        imageUrl = if (withPicture) "https://img.example/$n.jpg" else null,
    )

    private val shown = mutableStateOf<List<SimilarPostUi>>(emptyList())

    private fun show(items: List<SimilarPostUi>): SemanticsNodeInteraction {
        shown.value = items
        compose.setContent {
            HejtownikTheme(dynamicColor = false) {
                Surface { Box { SimilarPostsRow(items = shown.value, onOpenPost = {}, modifier = Modifier.testTag(RowTag)) } }
            }
        }
        compose.waitForIdle()
        return compose.onNodeWithTag(RowTag)
    }

    private fun SemanticsNodeInteraction.height() = fetchSemanticsNode().size.height

    private fun SemanticsNodeInteraction.heightWith(items: List<SimilarPostUi>): Int {
        shown.value = items
        compose.waitForIdle()
        return height()
    }

    private val textOnly = List(6) { card(it, withPicture = false) }
    private val pictureLast = List(5) { card(it, withPicture = false) } + card(5, withPicture = true)
    private val pictureFirst = listOf(card(0, withPicture = true)) + List(5) { card(it + 1, withPicture = false) }

    @Test
    fun theRowKeepsItsHeightWhileASwipeBringsCardsWithPicturesIntoAndOutOfView() {
        val row = show(pictureLast)
        val start = row.height()
        repeat(3) {
            row.performTouchInput { swipeLeft() }
            compose.waitForIdle()
            assertEquals(start, row.height(), "swipe left $it")
        }
        repeat(3) {
            row.performTouchInput { swipeRight() }
            compose.waitForIdle()
            assertEquals(start, row.height(), "swipe right $it")
        }
    }

    @Test
    fun theRowIsAsTallWhereverTheOnlyPictureIs() {
        val row = show(pictureFirst)
        assertEquals(row.height(), row.heightWith(pictureLast))
    }

    @Test
    fun aListOfTextOnlyCardsReservesNoRoomForAPictureItDoesNotHave() {
        val row = show(textOnly)
        val flat = row.height()
        val mixed = row.heightWith(pictureLast)
        assertTrue(flat < mixed, "text-only $flat px must be shorter than a row with a picture $mixed px")
    }

    private companion object {
        const val RowTag = "similar-row"
    }
}
