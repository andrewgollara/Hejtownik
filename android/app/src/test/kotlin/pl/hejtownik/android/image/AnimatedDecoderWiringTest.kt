package pl.hejtownik.android.image

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import pl.hejtownik.android.settings.AnimatedImages
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AnimatedDecoderWiringTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun twoFrameGif(): ByteArray {
        val header = "GIF89a".toByteArray(Charsets.US_ASCII) + byteArrayOf(1, 0, 1, 0, 0x80.toByte(), 0, 0, -1, -1, -1, 0, 0, 0)
        val loop = byteArrayOf(0x21, 0xFF.toByte(), 11) + "NETSCAPE2.0".toByteArray(Charsets.US_ASCII) + byteArrayOf(3, 1, 0, 0, 0)
        val frame = byteArrayOf(0x21, 0xF9.toByte(), 4, 0, 10, 0, 0, 0, 0x2C, 0, 0, 0, 0, 1, 0, 1, 0, 0, 2, 2, 0x44, 1, 0)
        return header + loop + frame + frame + byteArrayOf(0x3B)
    }

    private class CountingAnimated(val calls: AtomicInteger) : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder? {
            calls.incrementAndGet()
            return Decoder { DecodeResult(image = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).asImage(), isSampled = false) }
        }
    }

    private fun load(url: String, inputs: AnimationInputs): Pair<Any, Int> = runBlocking {
        val animatedCalls = AtomicInteger()
        val engine = MockEngine { respond(content = twoFrameGif(), headers = headersOf(HttpHeaders.ContentType, "image/gif")) }
        val loader = newAppImageLoader(
            context,
            httpClient = { createImageHttpClient(engine, userAgent = "Hejtownik/test") },
            animation = { inputs },
            animatedDecoder = CountingAnimated(animatedCalls),
        )
        val result = loader.execute(
            ImageRequest.Builder(context).data(url).diskCachePolicy(CachePolicy.DISABLED).memoryCachePolicy(CachePolicy.DISABLED).build(),
        )
        loader.shutdown()
        result to animatedCalls.get()
    }

    private val avatar = "https://cdn.hejto.pl/uploads/users/images/avatars/100x100/x.gif"
    private val picture = "https://cdn.hejto.pl/uploads/posts/images/1200x900/x.gif"

    @Test
    fun aGifAvatarIsHandedToTheAnimatedDecoderWhenTheSwitchIsOn() {
        val (result, calls) = load(avatar, AnimationInputs(animatedAvatars = true))
        assertIs<SuccessResult>(result)
        assertEquals(1, calls)
    }

    @Test
    fun aGifAvatarIsStillButNotBrokenWhenTheSwitchIsOff() {
        val (result, calls) = load(avatar, AnimationInputs(animatedAvatars = false))
        assertEquals(0, calls, "the animated decoder must not be asked")
        assertIs<SuccessResult>(result, "the first frame is shown, not an error: ${(result as? coil3.request.ErrorResult)?.throwable?.stackTraceToString()?.take(1500)}")
    }

    @Test
    fun aGifPictureFollowsTheNetworkChoice() {
        assertEquals(1, load(picture, AnimationInputs(animatedImages = AnimatedImages.WifiOnly, unmetered = true)).second)
        assertEquals(0, load(picture, AnimationInputs(animatedImages = AnimatedImages.WifiOnly, unmetered = false)).second)
        assertEquals(0, load(picture, AnimationInputs(animatedImages = AnimatedImages.Never)).second)
        assertEquals(0, load(picture, AnimationInputs(animationsOn = false)).second, "animation scale 0 = reduced motion")
    }
}
