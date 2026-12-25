package pl.hejtownik.android.ui.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import org.koin.compose.koinInject
import pl.hejtownik.android.R
import pl.hejtownik.android.route.RoutedPlayers
import pl.hejtownik.android.media.Resume
import pl.hejtownik.designsystem.component.MediaAspectRatio
import pl.hejtownik.designsystem.component.MediaSaveButton
import pl.hejtownik.designsystem.component.MediaSaveUi
import pl.hejtownik.designsystem.component.SaveStatusBar
import pl.hejtownik.designsystem.theme.MinTouchTarget

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(
    videoUrl: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    resume: Resume = Resume(0L, true),
    onPositionSaved: (positionMs: Long, playWhenReady: Boolean) -> Unit = { _, _ -> },
    save: MediaSaveUi? = null,
    players: RoutedPlayers = koinInject(),
) {

    if (!videoUrl.startsWith("https://")) {
        LaunchedEffect(videoUrl) { onClose() }
        return
    }
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }


    var current by remember { mutableStateOf<ExoPlayer?>(null) }
    val playerLabel = stringResource(R.string.media_player_label)


    val routeEpoch by players.epoch.collectAsState()

    DisposableEffect(videoUrl, attempt, routeEpoch) {
        val created = newPlayer(context, players, videoUrl, resume)
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        created.addListener(listener)
        current = created
        onDispose {
            current = null

            onPositionSaved(created.currentPosition, created.playWhenReady)
            created.removeListener(listener)
            created.release()
        }
    }
    val player = current

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(MediaAspectRatio)
            .clip(MaterialTheme.shapes.medium)
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    contentDescription = playerLabel
                }
            },
            update = { view -> view.player = player },
            onRelease = { view -> view.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (save != null) {
            MediaSaveButton(onClick = { save.onSave(0) }, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
            SaveStatusBar(
                status = save.status,
                onCancel = save.onCancel,
                onOpen = save.onOpen,
                onDismiss = save.onDismiss,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 8.dp, end = 8.dp, bottom = 56.dp),
            )
        }
        if (failed) {
            VideoError(
                onRetry = {
                    failed = false
                    attempt++
                },
                onClose = onClose,
            )
        }
    }
}

private fun newPlayer(context: Context, players: RoutedPlayers, videoUrl: String, resume: Resume): ExoPlayer =
    players.newBuilder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
             true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            setMediaItem(MediaItem.fromUri(videoUrl), resume.positionMs.coerceAtLeast(0L))
            prepare()
            playWhenReady = resume.playWhenReady
        }

@Composable
private fun VideoError(onRetry: () -> Unit, onClose: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.8f))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.media_error),
            style = MaterialTheme.typography.bodyMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.media_retry), color = Color.White)
            }
            TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                Text(stringResource(R.string.media_close), color = Color.White)
            }
        }
    }
}
