package pl.hejtownik.android.image

import coil3.intercept.Interceptor
import coil3.request.ErrorResult
import coil3.request.ImageResult
import pl.hejtownik.designsystem.markdown.safeExternalUrlOrNull

fun isHttpsImageModel(data: Any?): Boolean {
    if (data !is String) return false
    val safe = safeExternalUrlOrNull(data) ?: return false

    return safe.startsWith("https://") && safe.equals(data, ignoreCase = true)
}

class HttpsOnlyImageInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        if (isHttpsImageModel(request.data)) return chain.proceed()
        return ErrorResult(
            image = null,
            request = request,
            throwable = IllegalArgumentException("Only https images are loaded"),
        )
    }
}
