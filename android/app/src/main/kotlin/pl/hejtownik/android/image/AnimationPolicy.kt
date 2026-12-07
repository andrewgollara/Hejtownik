package pl.hejtownik.android.image

import coil3.Extras
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.intercept.Interceptor
import coil3.request.ImageResult
import coil3.request.Options
import pl.hejtownik.android.settings.AnimatedImages
import pl.hejtownik.android.settings.LocalSettings

data class AnimationInputs(
    val animatedAvatars: Boolean = true,
    val animatedImages: AnimatedImages = AnimatedImages.Always,
    val unmetered: Boolean = true,
    val animationsOn: Boolean = true,
) {
    companion object {
        fun of(settings: LocalSettings, unmetered: Boolean, animationsOn: Boolean) =
            AnimationInputs(settings.animatedAvatars, settings.animatedImages, unmetered, animationsOn)
    }
}

fun isAvatarUrl(url: String): Boolean = "/avatars/" in url

fun shouldAnimate(url: String, inputs: AnimationInputs): Boolean = when {
    !inputs.animationsOn -> false
    isAvatarUrl(url) -> inputs.animatedAvatars
    else -> when (inputs.animatedImages) {
        AnimatedImages.Always -> true
        AnimatedImages.WifiOnly -> inputs.unmetered
        AnimatedImages.Never -> false
    }
}

internal val AnimateKey = Extras.Key(default = true)

class AnimationPolicyInterceptor(private val inputs: () -> AnimationInputs) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val request = chain.request
        val url = request.data as? String ?: return chain.proceed()
        val animate = shouldAnimate(url, inputs())
        val marked = request.newBuilder()
            .apply { extras[AnimateKey] = animate }
            .memoryCacheKeyExtra("animate", if (animate) "1" else "0")
            .build()
        return chain.withRequest(marked).proceed()
    }
}

class PolicyDecoderFactory(private val delegate: Decoder.Factory) : Decoder.Factory {
    override fun create(result: SourceFetchResult, options: Options, imageLoader: coil3.ImageLoader): Decoder? =
        if (options.extras[AnimateKey] != false) delegate.create(result, options, imageLoader) else null
}
