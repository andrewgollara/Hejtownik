@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.designsystem.component

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.motion.LocalReducedMotion
import pl.hejtownik.designsystem.theme.HejtownikTheme

private const val TitleFadeMillis = 150

fun postBarShowsAuthor(firstVisibleItemIndex: Int, firstVisibleItemScrollOffset: Int, thresholdPx: Int): Boolean =
    firstVisibleItemIndex > 0 || firstVisibleItemScrollOffset >= thresholdPx

@Composable
fun HejtoPostTopBar(
    authorName: String,
    communityName: String?,
    showAuthor: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val reducedMotion = LocalReducedMotion.current
    TopAppBar(
        title = {
            Crossfade(
                targetState = showAuthor,
                animationSpec = if (reducedMotion) snap() else tween(TitleFadeMillis),
                label = "postBarTitle",
            ) { shown ->
                if (shown) {
                    Column {
                        Text(text = authorName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        communityName?.takeIf { it.isNotBlank() }?.let { community ->
                            Text(
                                text = community,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        modifier = modifier,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(HejtoIcons.ArrowBack, contentDescription = stringResource(R.string.ds_back))
            }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        colors = HejtoTopAppBarDefaults.colors(),
        expandedHeight = hejtoTopBarHeight(),
    )
}

@Composable
fun hejtoPostTopBarScrollBehavior(): TopAppBarScrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoPostTopBarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column {
                HejtoPostTopBar(authorName = samplePostDetail.authorName, communityName = samplePostDetail.communityName, showAuthor = false, onBack = {})
                HejtoPostTopBar(
                    authorName = samplePostDetail.authorName,
                    communityName = samplePostDetail.communityName,
                    showAuthor = true,
                    onBack = {},
                    actions = { HejtoPostMoreMenu(favorited = false, followed = false, onFollowToggle = {}, onReport = {}) },
                )
            }
        }
    }
}
