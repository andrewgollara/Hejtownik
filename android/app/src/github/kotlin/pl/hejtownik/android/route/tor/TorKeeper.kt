package pl.hejtownik.android.route.tor

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import pl.hejtownik.android.R
import pl.hejtownik.tor.TorNotificationSpec
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

fun interface TorStarter {
    fun start()
}

sealed interface TorStart {
    data object Started : TorStart

    data object Refused : TorStart
}

class TorKeeper(
    private val starter: TorStarter,
    private val visible: StateFlow<Boolean>,
    private val keepInBackground: Flow<Boolean>,
    private val idleAfter: Duration = 2.minutes,
) {
    suspend fun startWhenVisible(): TorStart {
        visible.first { it }
        return try {
            starter.start()
            TorStart.Started
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {

            TorStart.Refused
        }
    }

    suspend fun awaitIdle() {
        combine(visible, keepInBackground) { shown, needed -> !shown && !needed }
            .distinctUntilChanged()
            .mapLatest { idle ->
                if (idle) delay(idleAfter)
                idle
            }
            .first { it }
    }
}

class PlatformTorStarter(private val context: Context) : TorStarter {
    override fun start() {
        val spec = TorNotificationSpec(
            channelId = CHANNEL_ID,
            channelName = context.getString(R.string.tor_notification_channel),
            smallIcon = R.drawable.ic_notification,
            titleStarting = context.getString(R.string.tor_notification_title_starting),
            titleReady = context.getString(R.string.tor_notification_title_ready),
            text = context.getString(R.string.tor_notification_text),
            stopLabel = context.getString(R.string.tor_notification_stop),
            stop = TorIntents.stopAction(context),
            open = TorIntents.open(context),
        )
        context.startForegroundService(spec.putInto(TorIntents.host(context)))
    }

    companion object {
        const val CHANNEL_ID = "tor"
    }
}
