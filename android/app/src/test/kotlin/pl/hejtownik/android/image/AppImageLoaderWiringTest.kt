package pl.hejtownik.android.image

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class AppImageLoaderWiringTest {

    private val context: Application = ApplicationProvider.getApplicationContext()

    private fun loaderWithCountingEngine(): Pair<coil3.ImageLoader, AtomicInteger> {
        val requests = AtomicInteger()
        val engine = MockEngine {
            requests.incrementAndGet()
            respond(content = "", status = HttpStatusCode.NotFound)
        }
        return newAppImageLoader(context) { createImageHttpClient(engine, userAgent = "Hejtownik/test") } to requests
    }

    @Test
    fun everyModelThatIsNotAnHttpsUrlIsRefusedAndNeverReachesTheNetwork() = runBlocking {
        val (loader, requests) = loaderWithCountingEngine()
        for (model in listOf(
            "http://cdn.hejto.pl/a.jpg",
            "file:///sdcard/Download/secret.jpg",
            "content://com.android.contacts/contacts/1/photo",
            "/sdcard/a.jpg",
            " https://cdn.hejto.pl/a.jpg",
            "https://user:pw@cdn.hejto.pl/a.jpg",
        )) {
            val result = loader.execute(ImageRequest.Builder(context).data(model).build())
            val error = assertIs<ErrorResult>(result, model)
            assertTrue(error.throwable is IllegalArgumentException, "$model: refused by the https-only interceptor, was ${error.throwable}")
        }
        assertEquals(0, requests.get(), "a refused model must not cost a single network request")
    }

    @Test
    fun anHttpsUrlIsLetThroughToTheNetworkFetcher() = runBlocking {
        val (loader, requests) = loaderWithCountingEngine()
        val result = loader.execute(
            ImageRequest.Builder(context)
                .data("https://cdn.hejto.pl/a.jpg")

                .diskCachePolicy(CachePolicy.DISABLED)
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build(),
        )

        val error = assertIs<ErrorResult>(result)
        assertTrue(error.throwable !is IllegalArgumentException, "the interceptor must let an https URL pass, was ${error.throwable}")
        assertEquals(1, requests.get(), "an https URL reaches the engine exactly once (result: $result)")
    }
}
