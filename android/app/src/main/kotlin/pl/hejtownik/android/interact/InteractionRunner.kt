package pl.hejtownik.android.interact

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiResult

class Toggle(
    val key: String,
    val what: WriteKind,
    val target: String,
    val wantsOn: Boolean,
    val onRequireLogin: () -> Unit,
    val applyOptimistic: () -> Boolean,
    val rollback: () -> Unit,
    val write: suspend () -> ApiResult<Unit>,
    val onDone: () -> Unit = {},
    val onFinished: () -> Unit = {},
    val alreadySoCounts: Boolean = true,
)

class InteractionRunner(
    private val isLoggedIn: () -> Boolean,
    private val scope: CoroutineScope,
    private val messages: SnackbarController,
) {

    private val inFlight = HashSet<String>()

    fun run(request: Toggle) {
        if (!isLoggedIn()) {
            request.onRequireLogin()
            return
        }
        if (request.key in inFlight) return
        if (!request.applyOptimistic()) return
        inFlight += request.key
        scope.launch {

            try {
                val answer = request.write()
                val outcome = if (request.alreadySoCounts) answer.toOutcome(request.wantsOn) else answer.toCreateOutcome()
                inFlight -= request.key
                when (outcome) {
                    WriteOutcome.Done -> request.onDone()
                    WriteOutcome.LoginNeeded -> {
                        request.rollback()
                        request.onRequireLogin()
                    }
                    is WriteOutcome.Failed -> {
                        request.rollback()
                        messages.show(
                            SnackbarMessage(
                                text = SnackbarText.WriteFailed(request.what, outcome.reason, request.target),
                                action = SnackbarAction(SnackbarActionLabel.Retry) { run(request) },
                                length = SnackbarLength.Long,
                            ),
                        )
                    }
                }
            } finally {
                inFlight -= request.key
                request.onFinished()
            }
        }
    }
}
