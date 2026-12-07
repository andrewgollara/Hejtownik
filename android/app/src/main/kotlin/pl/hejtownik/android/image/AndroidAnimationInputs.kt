package pl.hejtownik.android.image

import android.content.Context
import android.net.ConnectivityManager
import android.provider.Settings
import pl.hejtownik.android.settings.LocalSettingsStore

fun animationsEnabled(context: Context): Boolean =
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

fun onUnmeteredNetwork(context: Context): Boolean = try {
    val manager = context.getSystemService(ConnectivityManager::class.java)
    manager != null && !manager.isActiveNetworkMetered
} catch (e: SecurityException) {
    false
}

fun liveAnimationInputs(context: Context, store: LocalSettingsStore): () -> AnimationInputs = {
    AnimationInputs.of(store.settings.value, unmetered = onUnmeteredNetwork(context), animationsOn = animationsEnabled(context))
}
