package pl.hejtownik.android.route.tor

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import pl.hejtownik.android.MainActivity
import pl.hejtownik.tor.TorHostComponents

internal object TorIntents {
    fun host(context: Context): Intent = Intent().setClassName(context.packageName, TorHostComponents.HOST_CLASS)

    fun stopAction(context: Context): PendingIntent =
        PendingIntent.getBroadcast(context, REQUEST_STOP, Intent(context, TorStopReceiver::class.java), FLAGS)

    fun open(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, REQUEST_OPEN,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            FLAGS,
        )

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private const val REQUEST_STOP = 1
    private const val REQUEST_OPEN = 2
}
