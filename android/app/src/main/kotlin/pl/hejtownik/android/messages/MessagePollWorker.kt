package pl.hejtownik.android.messages

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.auth.SessionState

class MessagePollWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {

    override suspend fun doWork(): Result = when (get<MessagePollRunner>().run(runAttemptCount)) {
        PollOutcome.Retry -> Result.retry()
        PollOutcome.Done, PollOutcome.Stop -> Result.success()
    }
}

class SessionPollSession(private val sessions: SessionManager) : PollSession {
    override suspend fun loggedInUser(): String? {
        if (sessions.state.value is SessionState.Unknown) sessions.restore()
        return (sessions.state.value as? SessionState.LoggedIn)?.username
    }
}
