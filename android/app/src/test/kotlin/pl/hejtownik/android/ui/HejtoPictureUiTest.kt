package pl.hejtownik.android.ui

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.asImage
import coil3.decode.DataSource
import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import coil3.request.SuccessResult
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.ComposeTestRules
import pl.hejtownik.designsystem.component.HejtoPicture
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.PictureIndicatorDelayMillis
import pl.hejtownik.designsystem.component.samplePosts
import pl.hejtownik.designsystem.theme.HejtownikTheme
import kotlin.test.assertEquals

@OptIn(DelicateCoilApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
class HejtoPictureUiTest {

    private val rules = ComposeTestRules()

    @get:Rule
    val chain: RuleChain = rules.chain

    private val compose get() = rules.compose

    private val loading = hasContentDescription("Wczytywanie")

    private class FakePictures {
        val requests = AtomicInteger()
        var gate = CompletableDeferred<Boolean>()

        val loader: ImageLoader
            get() = build(ApplicationProvider.getApplicationContext())

        fun build(context: android.content.Context): ImageLoader {
            val interceptor = object : Interceptor {
                override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
                    requests.incrementAndGet()
                    val request = chain.request
                    return if (gate.await()) {
                        SuccessResult(ColorDrawable(Color.RED).asImage(), request, DataSource.NETWORK)
                    } else {
                        ErrorResult(null, request, IOException("offline"))
                    }
                }
            }
            return ImageLoader.Builder(context).components { add(interceptor) }.build()
        }

        fun arrive() { gate.complete(true) }
        fun fail() { gate.complete(false) }
        fun nextRequest() { gate = CompletableDeferred() }
    }

    private fun show(fake: FakePictures, retryable: Boolean = true) {
        val loader = fake.loader
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HejtownikTheme {
                HejtoPicture(
                    model = "https://example.invalid/a.jpg",
                    contentDescription = "Obraz wpisu",
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    imageLoader = loader,
                    retryable = retryable,
                )
            }
        }
    }

    private fun advance(millis: Long) {
        compose.mainClock.advanceTimeBy(millis)
        compose.waitForIdle()
    }

    @Test
    fun aSlowPictureShowsTheIndicatorOnlyAfterTheDelay() {
        val fake = FakePictures()
        show(fake)
        advance(PictureIndicatorDelayMillis - 100)
        compose.onAllNodes(loading).assertCountEquals(0)
        advance(200)
        compose.onNode(loading).assertIsDisplayed()
        fake.arrive()
        advance(50)
        compose.onAllNodes(loading).assertCountEquals(0)
    }

    @Test
    fun aFastPictureNeverShowsTheIndicator() {
        val fake = FakePictures()
        show(fake)
        advance(100)
        fake.arrive()
        advance(PictureIndicatorDelayMillis * 3)
        compose.onAllNodes(loading).assertCountEquals(0)
        compose.onAllNodes(hasText("Spróbuj ponownie")).assertCountEquals(0)
    }

    @Test
    fun aFailedPictureShowsTheRetryAndTheTapAsksAgain() {
        val fake = FakePictures()
        show(fake)
        fake.fail()
        advance(50)
        compose.onAllNodes(loading).assertCountEquals(0)
        val retry = hasContentDescription("Nie udało się wczytać obrazu. Spróbuj ponownie")
        compose.onNode(retry).assertIsDisplayed().assertHasClickAction()
        assertEquals(1, fake.requests.get())

        fake.nextRequest()
        compose.onNode(retry).performClick()
        advance(50)
        advance(PictureIndicatorDelayMillis + 100)
        assertEquals(2, fake.requests.get())
        compose.onAllNodes(retry).assertCountEquals(0)
        compose.onNode(loading).assertIsDisplayed()

        fake.arrive()
        advance(50)
        compose.onAllNodes(loading).assertCountEquals(0)
        compose.onAllNodes(retry).assertCountEquals(0)
    }

    @Test
    fun aPictureInsideAButtonCardKeepsAPlainBoxWhenItFails() {
        val fake = FakePictures()
        show(fake, retryable = false)
        fake.fail()
        advance(PictureIndicatorDelayMillis + 100)
        compose.onAllNodes(loading).assertCountEquals(0)
        compose.onAllNodes(hasText("Spróbuj ponownie")).assertCountEquals(0)
    }

    @Test
    fun aMaskedCardRequestsNoPictureAndDrawsNoIndicator() {
        val fake = FakePictures()
        SingletonImageLoader.setUnsafe(fake.build(ApplicationProvider.getApplicationContext()))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HejtownikTheme {
                HejtoPostCard(
                    post = samplePosts.first().copy(imageUrl = "https://example.invalid/a.jpg", maskReason = "Treści 18+"),
                    onClick = {},
                    onLikeToggle = {},
                    onTagClick = {},
                    onLinkClick = {},
                )
            }
        }
        advance(PictureIndicatorDelayMillis * 3)
        assertEquals(0, fake.requests.get())
        compose.onAllNodes(loading).assertCountEquals(0)
        compose.onAllNodesWithContentDescription("Obraz wpisu").assertCountEquals(0)
    }

    @Test
    fun aSlowCardPictureShowsTheIndicatorInTheFeed() {
        val fake = FakePictures()
        SingletonImageLoader.setUnsafe(fake.build(ApplicationProvider.getApplicationContext()))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HejtownikTheme {
                HejtoPostCard(
                    post = samplePosts.first().copy(imageUrl = "https://example.invalid/a.jpg", maskReason = null),
                    onClick = {},
                    onLikeToggle = {},
                    onTagClick = {},
                    onLinkClick = {},
                )
            }
        }
        advance(PictureIndicatorDelayMillis + 100)
        compose.onNode(loading).assertIsDisplayed()
        compose.onNodeWithContentDescription("Obraz wpisu").assertIsDisplayed()
    }
}
