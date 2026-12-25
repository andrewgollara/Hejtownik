package pl.hejtownik.android.automation

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

internal object AutomationIntents {
    fun stopAction(context: Context): PendingIntent =
        PendingIntent.getBroadcast(context, REQUEST_STOP, Intent(context, QuestAutomationStopReceiver::class.java), FLAGS)

    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    private const val REQUEST_STOP = 164
}
