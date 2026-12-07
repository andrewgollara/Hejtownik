@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtownikTheme

private const val CarouselAspectRatio = HejtoCardMetrics.DetailPictureAspectRatio

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HejtoImageCarousel(
    images: List<DetailImageUi>,
    onImageClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    onImageLongClick: ((index: Int) -> Unit)? = null,
    firstImageModifier: Modifier = Modifier,
    state: PagerState = rememberPagerState { images.size },
    shape: Shape = MaterialTheme.shapes.large,
) {
    if (images.isEmpty()) return
    val zoom = stringResource(R.string.ds_zoom_image)
    val saveLabel = stringResource(R.string.ds_save_media)
    val position = stringResource(R.string.ds_carousel_page, (state.currentPage + 1).toString(), images.size.toString())
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(CarouselAspectRatio)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .semantics { stateDescription = position },
    ) {
        HorizontalPager(
            state = state,
            modifier = Modifier.fillMaxSize(),
            pageSpacing = 8.dp,

            key = { index -> "$index:${images[index].url}" },
        ) { page ->
            AsyncImage(
                model = images[page].url,
                contentDescription = stringResource(R.string.ds_post_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (page == 0) firstImageModifier else Modifier)
                    .combinedClickable(
                        onClickLabel = zoom,
                        role = Role.Button,
                        onLongClickLabel = if (onImageLongClick != null) saveLabel else null,
                        onLongClick = onImageLongClick?.let { { it(page) } },
                        onClick = { onImageClick(page) },
                    ),
            )
        }
        if (images.size > 1) {
            PageDots(
                count = images.size,
                current = state.currentPage,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    val reducedMotion = LocalReducedMotion.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val spec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
        val colorSpec = MaterialTheme.motionScheme.fastEffectsSpec<Color>()
        repeat(count) { index ->
            val selected = index == current
            val width by animateDpAsState(if (selected) 18.dp else 6.dp, if (reducedMotion) snap() else spec, label = "dotWidth")
            val color by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                if (reducedMotion) snap() else colorSpec,
                label = "dotColor",
            )
            Box(Modifier.width(width).height(6.dp).clip(CircleShape).background(color))
        }
    }
}

@PreviewLightDark
@Composable
private fun HejtoImageCarouselPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HejtoImageCarousel(images = samplePostDetail.images, onImageClick = {})
                HejtoImageCarousel(images = samplePostDetail.images.take(1), onImageClick = {})
            }
        }
    }
}
