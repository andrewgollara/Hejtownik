package pl.hejtownik.android.ui.media

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import pl.hejtownik.designsystem.theme.MinTouchTarget

@OptIn(UnstableApi::class)
@Composable
fun FilmPlayer(
    videoUrl: String,
    muted: Boolean,
    modifier: Modifier = Modifier,
    players: RoutedPlayers = koinInject(),
) {
    if (!videoUrl.startsWith("https://")) return
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }

    var current by remember { mutableStateOf<ExoPlayer?>(null) }
    val label = stringResource(R.string.media_player_label)
    val paused = stringResource(R.string.videos_paused)


    val routeEpoch by players.epoch.collectAsState()

    DisposableEffect(videoUrl, attempt, routeEpoch) {
        val created = newFilmPlayer(context, players, videoUrl, muted)
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = true
            }
        }
        created.addListener(listener)
        current = created
        onDispose {
            current = null
            created.removeListener(listener)
            created.release()
        }
    }
    val player = current
    LaunchedEffect(player, muted) {
        player ?: return@LaunchedEffect
        player.volume = if (muted) 0f else 1f
        player.setAudioAttributes(filmAudioAttributes,  !muted)

        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, muted).build()
    }

    Box(modifier = modifier.background(Color.Transparent)) {
        AndroidView(
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                    contentDescription = label
                }
            },
            update = { view -> view.player = player },
            onRelease = { view -> view.player = null },
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClickLabel = paused) { current?.let { it.playWhenReady = !it.playWhenReady } },
        )
        if (failed) {
            Column(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.8f)).padding(12.dp),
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
                TextButton(
                    onClick = {
                        failed = false
                        attempt++
                    },
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) {
                    Text(stringResource(R.string.media_retry), color = Color.White)
                }
            }
        }
    }
}

private val filmAudioAttributes: AudioAttributes =
    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()

private fun newFilmPlayer(context: Context, players: RoutedPlayers, videoUrl: String, muted: Boolean): ExoPlayer =
    players.newBuilder(context)
        .setAudioAttributes(filmAudioAttributes,  !muted)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            volume = if (muted) 0f else 1f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(MediaItem.fromUri(videoUrl))
            prepare()
            playWhenReady = true
        }
