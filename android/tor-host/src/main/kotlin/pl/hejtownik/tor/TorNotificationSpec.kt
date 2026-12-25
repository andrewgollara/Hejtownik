package pl.hejtownik.tor

import android.app.PendingIntent
import android.content.Intent
import android.os.Build

class TorNotificationSpec(
    val channelId: String,
    val channelName: String,
    val smallIcon: Int,
    val titleStarting: String,
    val titleReady: String,
    val text: String,
    val stopLabel: String,
    val stop: PendingIntent,
    val open: PendingIntent?,
) {
    fun putInto(intent: Intent): Intent = intent
        .putExtra(KEY_CHANNEL_ID, channelId)
        .putExtra(KEY_CHANNEL_NAME, channelName)
        .putExtra(KEY_ICON, smallIcon)
        .putExtra(KEY_TITLE_STARTING, titleStarting)
        .putExtra(KEY_TITLE_READY, titleReady)
        .putExtra(KEY_TEXT, text)
        .putExtra(KEY_STOP_LABEL, stopLabel)
        .putExtra(KEY_STOP, stop)
        .apply { if (open != null) putExtra(KEY_OPEN, open) }

    companion object {
        private const val KEY_CHANNEL_ID = "pl.hejtownik.tor.extra.CHANNEL_ID"
        private const val KEY_CHANNEL_NAME = "pl.hejtownik.tor.extra.CHANNEL_NAME"
        private const val KEY_ICON = "pl.hejtownik.tor.extra.ICON"
        private const val KEY_TITLE_STARTING = "pl.hejtownik.tor.extra.TITLE_STARTING"
        private const val KEY_TITLE_READY = "pl.hejtownik.tor.extra.TITLE_READY"
        private const val KEY_TEXT = "pl.hejtownik.tor.extra.TEXT"
        private const val KEY_STOP_LABEL = "pl.hejtownik.tor.extra.STOP_LABEL"
        private const val KEY_STOP = "pl.hejtownik.tor.extra.STOP"
        private const val KEY_OPEN = "pl.hejtownik.tor.extra.OPEN"

        fun from(intent: Intent?): TorNotificationSpec? {
            intent ?: return null
            return try {
                TorNotificationSpec(
                    channelId = intent.getStringExtra(KEY_CHANNEL_ID) ?: return null,
                    channelName = intent.getStringExtra(KEY_CHANNEL_NAME) ?: return null,
                    smallIcon = intent.getIntExtra(KEY_ICON, 0).takeIf { it != 0 } ?: return null,
                    titleStarting = intent.getStringExtra(KEY_TITLE_STARTING) ?: return null,
                    titleReady = intent.getStringExtra(KEY_TITLE_READY) ?: return null,
                    text = intent.getStringExtra(KEY_TEXT) ?: return null,
                    stopLabel = intent.getStringExtra(KEY_STOP_LABEL) ?: return null,
                    stop = pending(intent, KEY_STOP) ?: return null,
                    open = pending(intent, KEY_OPEN),
                )
            } catch (_: RuntimeException) {

                null
            }
        }

        @Suppress("DEPRECATION")
        private fun pending(intent: Intent, key: String): PendingIntent? =
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(key, PendingIntent::class.java) else intent.getParcelableExtra(key) as? PendingIntent
    }
}
