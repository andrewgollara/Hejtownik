@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun HejtoDetailTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null,
    scrollBehavior: TopAppBarScrollBehavior? = null,
    titleContent: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    colors: TopAppBarColors = HejtoTopAppBarDefaults.colors(),
) {
    TopAppBar(
        title = titleContent ?: { Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        modifier = modifier,
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(HejtoIcons.ArrowBack, contentDescription = stringResource(R.string.ds_back))
            }
        },
        actions = {
            if (onShare != null) {
                IconButton(onClick = onShare) {
                    Icon(HejtoIcons.Share, contentDescription = stringResource(R.string.ds_share))
                }
            }
            actions()
        },
        scrollBehavior = scrollBehavior,
        colors = colors,
        expandedHeight = hejtoTopBarHeight(),
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoDetailTopBarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoDetailTopBar(title = samplePostDetail.communityName.orEmpty(), onBack = {}, onShare = {})
        }
    }
}
