package pl.hejtownik.android.ui.media

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import pl.hejtownik.android.media.EmbedStep
import pl.hejtownik.android.media.MediaPlayback
import pl.hejtownik.android.media.embedStep
import pl.hejtownik.android.mediasave.MediaKind
import pl.hejtownik.core.link.embedSpecOrNull
import pl.hejtownik.designsystem.component.HejtoLinkPreviewCard
import pl.hejtownik.designsystem.component.HejtoVideoThumbnail
import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.markdown.openExternalUrl

class MediaPlaybackViewModel : ViewModel() {
    val playback = MediaPlayback()
}

@Composable
fun rememberMediaPlayback(): MediaPlayback {
    val playback = viewModel<MediaPlaybackViewModel>().playback
    val activity = LocalActivity.current

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (activity?.isChangingConfigurations != true) playback.stopAll()
    }
    return playback
}

@Composable
fun PlayableMedia(
    media: MediaUi,
    playbackId: String,
    playback: MediaPlayback,
    modifier: Modifier = Modifier,
    descriptionMaxLines: Int = 2,

    number: Int? = null,
) {
    val uriHandler = LocalUriHandler.current
    val activity = LocalActivity.current
    when (media) {
        is MediaUi.UploadedVideo -> {
            if (playback.isActive(playbackId)) {

                DisposableEffect(playbackId) {
                    onDispose { if (activity?.isChangingConfigurations != true) playback.stop(playbackId) }
                }
                val save = rememberMediaSave()
                val failureText = saveFailureText()
                val busyText = stringResource(R.string.media_save_busy)
                VideoPlayer(
                    videoUrl = media.videoUrl,
                    save = save.viewerUi(MediaKind.Video, failureText, busyText, owns = { it == media.videoUrl }) { media.videoUrl },
                    onClose = { playback.stop(playbackId) },
                    modifier = modifier.stopWhenHidden(playback, playbackId),
                    resume = playback.resumeOf(playbackId),
                    onPositionSaved = { position, playing -> playback.savePosition(playbackId, position, playing) },
                )
            } else {
                HejtoVideoThumbnail(
                    thumbnailUrl = media.thumbnailUrl,
                    onPlay = { playback.start(playbackId) },
                    modifier = modifier,
                )
            }
        }
        is MediaUi.LinkPreview -> {

            val spec = remember(media.url) { embedSpecOrNull(media.url) }
            val policy = LocalEmbedPolicy.current

            var confirmed by remember(playbackId) { mutableStateOf(false) }
            val step = embedStep(policy, canEmbed = spec != null, confirmed = confirmed)
            if (spec != null && playback.isActive(playbackId) && step != EmbedStep.LinkOnly) {
                DisposableEffect(playbackId) {
                    onDispose {
                        if (activity?.isChangingConfigurations != true) {
                            playback.stop(playbackId)

                            confirmed = false
                        }
                    }
                }

                Box(modifier = modifier.stopWhenHidden(playback, playbackId)) {
                    if (step == EmbedStep.AskFirst) {
                        EmbedAsk(
                            providerLabel = stringResource(spec.provider.labelRes()),
                            onPlay = { confirmed = true },
                            onOpenExternal = {
                                playback.stop(playbackId)
                                uriHandler.openExternalUrl(media.url)
                            },
                        )
                    } else {
                        EmbedPlayer(
                            spec = spec,
                            linkUrl = media.url,
                            onOpenExternal = { url -> uriHandler.openExternalUrl(url) },
                        )
                    }
                }
            } else {
                HejtoLinkPreviewCard(
                    preview = media,
                    onClick = { if (spec != null && policy.tapStartsPlayer) playback.start(playbackId) else uriHandler.openExternalUrl(media.url) },
                    modifier = modifier,
                    playsInline = spec != null && policy.tapStartsPlayer,
                    descriptionMaxLines = descriptionMaxLines,
                    number = number,
                )
            }
        }
    }
}

private const val NEVER_SEEN_GRACE_MS = 1_500L

private const val SEEN_FRACTION = 0.1f

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.stopWhenHidden(playback: MediaPlayback, id: String): Modifier {
    val activity = LocalActivity.current
    var seen by remember(id) { mutableStateOf(false) }
    LaunchedEffect(id) {
        delay(NEVER_SEEN_GRACE_MS)
        if (!seen) playback.stop(id)
    }
    return onVisibilityChanged(minFractionVisible = SEEN_FRACTION) { visible ->

        if (visible) seen = true else if (activity?.isChangingConfigurations != true) playback.stop(id)
    }
}
