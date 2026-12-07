package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme

internal const val MaxZoom = 5f

private const val DoubleTapZoom = 2.5f

internal fun maxPanOffset(viewSize: Float, scale: Float): Float = (viewSize * (scale - 1f) / 2f).coerceAtLeast(0f)

internal fun clampPan(value: Float, viewSize: Float, scale: Float): Float {
    val limit = maxPanOffset(viewSize, scale)
    return value.coerceIn(-limit, limit)
}

@Composable
fun HejtoImageViewer(
    images: List<DetailImageUi>,
    startIndex: Int,
    onDismiss: () -> Unit,
    save: MediaSaveUi? = null,
) {
    if (images.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val state = rememberPagerState(initialPage = startIndex.coerceIn(0, images.lastIndex)) { images.size }
        val position = stringResource(R.string.ds_carousel_page, (state.currentPage + 1).toString(), images.size.toString())
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = state, modifier = Modifier.fillMaxSize(), key = { index -> "$index:${images[index].fullUrl}" }) { page ->
                ZoomableImage(url = images[page].fullUrl)
            }
            Box(Modifier.safeDrawingPadding().fillMaxSize()) {
                Row(Modifier.align(Alignment.TopEnd).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (save != null) MediaSaveButton(onClick = { save.onSave(state.currentPage) })
                    IconButton(
                        onClick = onDismiss,
                        colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Black.copy(alpha = 0.5f), contentColor = Color.White),
                    ) {
                        Icon(HejtoIcons.Close, contentDescription = stringResource(R.string.ds_close))
                    }
                }
                if (save != null) {
                    SaveStatusBar(
                        status = save.status,
                        onCancel = save.onCancel,
                        onOpen = save.onOpen,
                        onDismiss = save.onDismiss,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = if (images.size > 1) 64.dp else 16.dp),
                    )
                }
                if (images.size > 1) {
                    Text(
                        text = position,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(16.dp)
                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomableImage(url: String) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val description = stringResource(R.string.ds_post_image)
    AsyncImage(
        model = url,
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = DoubleTapZoom
                        }
                    },
                )
            }
            .pointerInput(Unit) {

                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pinching = event.changes.size > 1
                        if (pinching || scale > 1f) {
                            val newScale = (scale * event.calculateZoom()).coerceIn(1f, MaxZoom)
                            val pan = event.calculatePan()
                            scale = newScale
                            offset = if (newScale > 1f) {
                                Offset(
                                    clampPan(offset.x + pan.x, size.width.toFloat(), newScale),
                                    clampPan(offset.y + pan.y, size.height.toFloat(), newScale),
                                )
                            } else {
                                Offset.Zero
                            }
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            }
            .semantics { contentDescription = description },
    )
}

@PreviewLightDark
@Composable
private fun HejtoImageViewerPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {

            Box(Modifier.fillMaxSize().background(Color.Black)) {
                ZoomableImage(url = "https://example.invalid/jeden.jpg")
            }
        }
    }
}
