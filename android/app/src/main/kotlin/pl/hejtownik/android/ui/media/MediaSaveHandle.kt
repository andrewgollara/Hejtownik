package pl.hejtownik.android.ui.media

import android.Manifest
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.mediasave.MediaKind
import pl.hejtownik.android.mediasave.MediaSaveController
import pl.hejtownik.android.mediasave.MediaSaveState
import pl.hejtownik.android.mediasave.MediaSaveViewModel
import pl.hejtownik.android.mediasave.SaveFailure
import pl.hejtownik.android.mediasave.isOwnedBy
import pl.hejtownik.android.mediasave.shouldCancelOnClose
import pl.hejtownik.android.mediasave.hasLegacyStoragePermission
import pl.hejtownik.android.mediasave.openSavedMedia
import pl.hejtownik.android.mediasave.needsLegacyStoragePermission
import pl.hejtownik.designsystem.component.MediaSaveUi
import pl.hejtownik.designsystem.component.SaveStatusUi

@StringRes
fun SaveFailure.messageRes(): Int = when (this) {
    SaveFailure.Refused -> R.string.media_save_failed_refused
    SaveFailure.Network -> R.string.media_save_failed_network
    SaveFailure.NotFound -> R.string.media_save_failed_not_found
    SaveFailure.TooLarge -> R.string.media_save_failed_too_large
    SaveFailure.BadType -> R.string.media_save_failed_bad_type
    SaveFailure.Storage -> R.string.media_save_failed_storage
    SaveFailure.Write -> R.string.media_save_failed_write
    SaveFailure.PermissionDenied -> R.string.media_save_failed_permission
}

fun MediaSaveState.toStatusUi(message: (SaveFailure) -> String): SaveStatusUi = when (this) {
    MediaSaveState.Idle -> SaveStatusUi.Idle
    is MediaSaveState.Saving -> SaveStatusUi.Saving(fraction)
    is MediaSaveState.Saved -> SaveStatusUi.Saved
    is MediaSaveState.Failed -> SaveStatusUi.Failed(message(reason))
}

class MediaSaveHandle(
    val state: MediaSaveState,
    private val controller: MediaSaveController,
    private val begin: (url: String, kind: MediaKind) -> Boolean,
    private val context: Context,
    private val startedHere: MutableState<Boolean>,
    private val busy: MutableState<Boolean>,
) {

    fun start(url: String, kind: MediaKind): Boolean {
        val accepted = begin(url, kind)
        busy.value = !accepted
        if (accepted) startedHere.value = true
        return accepted
    }

    fun cancel() = controller.cancel()

    fun dismiss() = controller.dismiss()

    fun open() {
        val saved = state as? MediaSaveState.Saved ?: return
        openSavedMedia(context, saved.uri, saved.mime)
    }

    fun closeViewer(owns: (String) -> Boolean) {
        busy.value = false
        if (shouldCancelOnClose(state, startedHere.value, owns)) controller.cancel(state.url)
        if (startedHere.value && state.isOwnedBy(owns)) controller.dismiss(state.url)
    }

    fun viewerUi(kind: MediaKind, message: (SaveFailure) -> String, busyText: String, owns: (String) -> Boolean, urlOf: (Int) -> String?) = MediaSaveUi(
        status = when {
            busy.value -> SaveStatusUi.Failed(busyText)
            !state.isOwnedBy(owns) -> SaveStatusUi.Idle
            else -> state.toStatusUi(message)
        },
        onSave = { index -> urlOf(index)?.let { start(it, kind) } },
        onCancel = { if (state.isOwnedBy(owns)) controller.cancel(state.url) },
        onOpen = ::open,
        onDismiss = {
            busy.value = false
            if (state.isOwnedBy(owns)) controller.dismiss(state.url)
        },
    )
}

@Composable
fun rememberMediaSave(): MediaSaveHandle {
    val context = LocalContext.current
    val controller = koinViewModel<MediaSaveViewModel>().controller
    val state by controller.state.collectAsStateWithLifecycle()

    var waitingUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var waitingKind by rememberSaveable { mutableStateOf<String?>(null) }
    val startedHere = remember { mutableStateOf(false) }
    val busy = remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val url = waitingUrl
        val kind = waitingKind?.let { name -> MediaKind.entries.firstOrNull { it.name == name } }
        waitingUrl = null
        waitingKind = null
        if (url != null && kind != null) {
            if (granted) controller.start(url, kind) else controller.denied(url)
        }
    }
    val begin: (String, MediaKind) -> Boolean = { url, kind ->
        when {
            controller.state.value is MediaSaveState.Saving -> false
            needsLegacyStoragePermission() && !hasLegacyStoragePermission(context) -> {
                waitingUrl = url
                waitingKind = kind.name
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                true
            }
            else -> controller.start(url, kind)
        }
    }
    return MediaSaveHandle(state, controller, begin, context, startedHere, busy)
}

@Composable
fun saveFailureText(): (SaveFailure) -> String {
    val context = LocalContext.current
    return { reason -> context.getString(reason.messageRes()) }
}
