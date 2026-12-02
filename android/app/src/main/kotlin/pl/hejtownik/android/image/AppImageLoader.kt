package pl.hejtownik.android.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.network.ktor3.KtorNetworkFetcherFactory
import io.ktor.client.HttpClient

fun newAppImageLoader(context: PlatformContext, httpClient: () -> HttpClient = { createImageHttpClient() }): ImageLoader =
    ImageLoader.Builder(context)
        .components {
            add(HttpsOnlyImageInterceptor())
            add(KtorNetworkFetcherFactory(httpClient = httpClient))
        }
        .build()
