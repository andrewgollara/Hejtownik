package pl.hejtownik.android.mediasave

import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import pl.hejtownik.android.image.ImageHopRefusedException
import pl.hejtownik.android.image.ImageTooLargeException
import java.io.IOException

class KtorMediaFetcher(clientFactory: () -> HttpClient) : MediaFetcher {
    private val client by lazy(clientFactory)

    override suspend fun <T> open(url: String, block: suspend (MediaBody) -> T): T {

        var fromBlock: Throwable? = null
        try {
            return client.prepareGet(url).execute { response ->
                when {
                    response.status.value in 200..299 -> Unit
                    response.status.value == 404 || response.status.value == 410 -> throw MediaFetchException(MediaFetchProblem.NotFound)
                    else -> throw MediaFetchException(MediaFetchProblem.Network)
                }
                try {
                    block(KtorBody(response, response.bodyAsChannel()))
                } catch (t: Throwable) {
                    fromBlock = t
                    throw t
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e === fromBlock) throw e
            throw when (e) {
                is MediaFetchException -> e
                is ImageTooLargeException -> MediaFetchException(MediaFetchProblem.TooLarge, e)
                is ImageHopRefusedException -> MediaFetchException(MediaFetchProblem.Refused, e)
                else -> MediaFetchException(MediaFetchProblem.Network, e)
            }
        }
    }
}

private class KtorBody(response: HttpResponse, private val channel: ByteReadChannel) : MediaBody {
    override val contentType: String? = response.headers[HttpHeaders.ContentType]
    override val contentLength: Long? = response.contentLength()

    override suspend fun read(buffer: ByteArray): Int = try {
        channel.readAvailable(buffer, 0, buffer.size)
    } catch (e: CancellationException) {
        throw e
    } catch (e: ImageTooLargeException) {
        throw MediaFetchException(MediaFetchProblem.TooLarge, e)
    } catch (e: IOException) {
        throw MediaFetchException(MediaFetchProblem.Network, e)
    }
}
