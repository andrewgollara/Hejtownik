package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.compose.LocalPlatformContext
import kotlinx.coroutines.delay
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

const val PictureIndicatorDelayMillis: Long = 400L

@Composable
fun HejtoPicture(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    imageLoader: ImageLoader? = null,
    indicatorDelayMillis: Long = PictureIndicatorDelayMillis,
    retryable: Boolean = true,
    onSuccess: ((AsyncImagePainter.State.Success) -> Unit)? = null,
) {
    val loader = imageLoader ?: SingletonImageLoader.get(LocalPlatformContext.current)
    var attempt by remember(model) { mutableIntStateOf(0) }
    var state by remember(model) { mutableStateOf<AsyncImagePainter.State>(AsyncImagePainter.State.Empty) }
    val pending = state is AsyncImagePainter.State.Loading ||
        (state is AsyncImagePainter.State.Empty && model != null && model != "")
    var indicatorShown by remember(model) { mutableStateOf(false) }
    LaunchedEffect(model, attempt, pending) {
        indicatorShown = false
        if (pending) {
            delay(indicatorDelayMillis)
            indicatorShown = true
        }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        key(attempt) {
            AsyncImage(
                model = model,
                contentDescription = contentDescription,
                imageLoader = loader,
                contentScale = contentScale,
                onState = { next ->
                    state = next
                    if (next is AsyncImagePainter.State.Success) onSuccess?.invoke(next)
                },
                modifier = Modifier.matchParentSize(),
            )
        }
        if (state is AsyncImagePainter.State.Error) {
            if (retryable) PictureRetry(onRetry = {
                state = AsyncImagePainter.State.Empty
                attempt++
            })
        } else if (pending && indicatorShown) {
            HejtoLoadingIndicator()
        }
    }
}

@Composable
private fun PictureRetry(onRetry: () -> Unit) {
    val failed = stringResource(R.string.ds_picture_failed)
    val retry = stringResource(R.string.ds_picture_retry)
    val described = stringResource(R.string.ds_picture_failed_described, failed, retry)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = retry, role = Role.Button, onClick = onRetry)
            .semantics { contentDescription = described },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.heightIn(min = MinTouchTarget).padding(HejtoSpacing.m),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs, Alignment.CenterVertically),
        ) {
            Icon(
                imageVector = HejtoIcons.Error,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = failed,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = retry,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
