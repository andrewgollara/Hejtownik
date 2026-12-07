package pl.hejtownik.android.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.decode.Decoder
import coil3.gif.AnimatedImageDecoder
import coil3.serviceLoaderEnabled
import coil3.network.ktor3.KtorNetworkFetcherFactory
import io.ktor.client.HttpClient

fun newAppImageLoader(
    context: PlatformContext,
    animation: () -> AnimationInputs = { AnimationInputs() },
    animatedDecoder: Decoder.Factory = AnimatedImageDecoder.Factory(),
    httpClient: () -> HttpClient = { createImageHttpClient() },
): ImageLoader =
    ImageLoader.Builder(context)

        .serviceLoaderEnabled(false)
        .components {
            add(HttpsOnlyImageInterceptor())
            add(AnimationPolicyInterceptor(animation))
            add(PolicyDecoderFactory(animatedDecoder))
            add(KtorNetworkFetcherFactory(httpClient = httpClient))
        }
        .build()
