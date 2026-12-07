package pl.hejtownik.android.mediasave

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

sealed interface MediaSaveState {
    val url: String?

    data object Idle : MediaSaveState {
        override val url: String? = null
    }

    data class Saving(override val url: String, val done: Long, val total: Long?) : MediaSaveState {

        val fraction: Float? get() = total?.takeIf { it > 0 }?.let { (done.toFloat() / it).coerceIn(0f, 1f) }
    }

    data class Saved(override val url: String, val uri: String, val mime: String) : MediaSaveState

    data class Failed(override val url: String, val reason: SaveFailure) : MediaSaveState
}

fun MediaSaveState.isOwnedBy(owns: (String) -> Boolean): Boolean = url?.let(owns) == true

fun shouldCancelOnClose(state: MediaSaveState, startedHere: Boolean, owns: (String) -> Boolean): Boolean =
    startedHere && state is MediaSaveState.Saving && state.isOwnedBy(owns)

class MediaSaveController(private val saver: MediaSaver, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<MediaSaveState>(MediaSaveState.Idle)
    val state: StateFlow<MediaSaveState> = _state.asStateFlow()
    private var job: Job? = null
    private val token = AtomicInteger()

    fun start(url: String, kind: MediaKind): Boolean {
        if (_state.value is MediaSaveState.Saving) return false
        val request = saveRequestOrNull(url, kind)
        if (request == null) {
            _state.value = MediaSaveState.Failed(url, SaveFailure.Refused)
            return true
        }
        val mine = token.incrementAndGet()
        fun publish(next: MediaSaveState) {
            if (token.get() == mine) _state.value = next
        }
        _state.value = MediaSaveState.Saving(url, 0L, null)
        job = scope.launch {
            try {
                val result = saver.save(request) { done, total -> publish(MediaSaveState.Saving(url, done, total)) }
                publish(
                    when (result) {
                        is SaveResult.Saved -> MediaSaveState.Saved(url, result.uri, result.mime)
                        is SaveResult.Failed -> MediaSaveState.Failed(url, result.reason)
                    },
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {

                publish(MediaSaveState.Failed(url, SaveFailure.Storage))
            }
        }
        return true
    }

    fun denied(url: String) {
        if (_state.value !is MediaSaveState.Saving) _state.value = MediaSaveState.Failed(url, SaveFailure.PermissionDenied)
    }

    fun cancel(onlyUrl: String? = null) {
        if (onlyUrl != null && _state.value.url != onlyUrl) return
        token.incrementAndGet()
        job?.cancel()
        job = null
        if (_state.value is MediaSaveState.Saving) _state.value = MediaSaveState.Idle
    }

    fun dismiss(onlyUrl: String? = null) {
        if (onlyUrl != null && _state.value.url != onlyUrl) return
        if (_state.value !is MediaSaveState.Saving) _state.value = MediaSaveState.Idle
    }
}
