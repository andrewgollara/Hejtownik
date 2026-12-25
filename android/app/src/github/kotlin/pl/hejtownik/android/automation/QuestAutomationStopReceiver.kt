package pl.hejtownik.android.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.context.GlobalContext

class QuestAutomationStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {

        GlobalContext.getOrNull()?.get<QuestAutomationController>()?.requestStop()
    }
}
