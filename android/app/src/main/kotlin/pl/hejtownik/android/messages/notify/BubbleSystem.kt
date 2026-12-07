package pl.hejtownik.android.messages.notify

import android.app.NotificationManager
import android.content.Context
import android.os.Build

class BubbleSystem(context: Context) {
    private val manager = context.applicationContext.getSystemService(NotificationManager::class.java)

    fun allowed(): Boolean? {
        if (manager == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.bubblePreference != NotificationManager.BUBBLE_PREFERENCE_NONE
        } else {
            @Suppress("DEPRECATION")
            manager.areBubblesAllowed()
        }
    }

    fun selectedOnly(): Boolean =
        manager != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && manager.bubblePreference == NotificationManager.BUBBLE_PREFERENCE_SELECTED
}
