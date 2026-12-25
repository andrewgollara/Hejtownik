package pl.hejtownik.android.route

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.flow.StateFlow
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import pl.hejtownik.core.platform.defaultUserAgent
import pl.hejtownik.core.route.RoutePolicy
import pl.hejtownik.core.route.applyRoute
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
class RoutedPlayers(
    private val route: RoutePolicy,
    private val userAgent: String = defaultUserAgent(),
) {
    val epoch: StateFlow<Int> get() = route.epoch

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(CookieJar.NO_COOKIES)
            .cache(null)
            .followRedirects(true)
            .followSslRedirects(false)
            .connectTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .applyRoute(route)
            .build()
    }

    @Suppress("UNUSED_PARAMETER")
    fun dataSourceFactory(context: Context): DataSource.Factory = OkHttpDataSource.Factory(client).setUserAgent(userAgent)

    fun newBuilder(context: Context): ExoPlayer.Builder =
        ExoPlayer.Builder(context, DefaultMediaSourceFactory(dataSourceFactory(context)))

    private companion object {
        const val DEFAULT_TIMEOUT_MS = 8_000L
    }
}
