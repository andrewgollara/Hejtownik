package pl.hejtownik.android.image

import android.content.Context
import coil3.ImageLoader
import coil3.serviceLoaderEnabled
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageResult

fun isPickedImageModel(data: Any?): Boolean {
    if (data !is String) return false
    if (!data.startsWith("content://", ignoreCase = true)) return false
    if (data.length <= "content://".length) return false
    return data.none { it.isISOControl() || it.isWhitespace() }
}

class PickedImageOnlyInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        if (isPickedImageModel(request.data)) return chain.proceed()
        return ErrorResult(
            image = null,
            request = request,
            throwable = IllegalArgumentException("Only picked pictures are loaded here"),
        )
    }
}

fun createPickedImageLoader(context: Context): ImageLoader =
    ImageLoader.Builder(context)

        .serviceLoaderEnabled(false)
        .components { add(PickedImageOnlyInterceptor()) }
        .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.05).build() }
        .build()
