package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoCardMetrics
import pl.hejtownik.designsystem.theme.HejtoElevation
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoPostBottomBar(
    liked: Boolean,
    likeCount: Int,
    onLikeToggle: (Boolean) -> Unit,
    commentCount: Int,
    onCommentsClick: (() -> Unit)?,
    favorited: Boolean,
    onFavoriteToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    likesEnabled: Boolean = true,
    favoritesEnabled: Boolean = true,
    likeHaptics: Boolean = true,
    onShowReactions: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    windowInsets: WindowInsets = WindowInsets(0, 0, 0, 0),
    commentArea: @Composable () -> Unit,
) {
    Surface(modifier = modifier.fillMaxWidth(), color = HejtoElevation.Sticky.container()) {
        Column(Modifier.windowInsetsPadding(windowInsets)) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = HejtoSpacing.screenMargin, end = HejtoSpacing.s, top = HejtoSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                val pill = MaterialTheme.colorScheme.surfaceContainerHighest
                LikePill(liked = liked, count = likeCount, onToggle = onLikeToggle, enabled = likesEnabled, haptics = likeHaptics, container = pill, onShowReactions = onShowReactions)
                CommentPill(count = commentCount, onClick = onCommentsClick, container = pill)
                Spacer(Modifier.weight(1f))
                HejtoToggleIconButton(
                    checked = favorited,
                    onCheckedChange = onFavoriteToggle,
                    checkedIcon = HejtoIcons.Bookmark,
                    uncheckedIcon = HejtoIcons.BookmarkOutline,
                    actionWhenOff = stringResource(R.string.ds_favorite_add),
                    actionWhenOn = stringResource(R.string.ds_favorite_remove),
                    stateWhenOff = stringResource(R.string.ds_favorite_state_off),
                    stateWhenOn = stringResource(R.string.ds_favorite_state_on),
                    enabled = favoritesEnabled,
                    disabledState = stringResource(R.string.ds_favorite_disabled),
                    haptics = likeHaptics,
                )
                if (onShare != null) {
                    IconButton(onClick = onShare, modifier = Modifier.size(MinTouchTarget)) {
                        Icon(
                            imageVector = HejtoIcons.Share,
                            contentDescription = stringResource(R.string.ds_share),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(HejtoCardMetrics.icon),
                        )
                    }
                }
            }
            Column(Modifier.padding(start = HejtoSpacing.screenMargin, end = HejtoSpacing.screenMargin, bottom = HejtoSpacing.s)) {
                commentArea()
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoPostBottomBarPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l)) {
                HejtoPostBottomBar(
                    liked = true,
                    likeCount = 1_234,
                    onLikeToggle = {},
                    commentCount = 22,
                    onCommentsClick = {},
                    favorited = true,
                    onFavoriteToggle = {},
                    onShare = {},
                ) {
                    HejtoCommentPrompt(text = "Zaloguj się, aby komentować", onClick = {})
                }
                HejtoPostBottomBar(
                    liked = false,
                    likeCount = 0,
                    onLikeToggle = {},
                    commentCount = 0,
                    onCommentsClick = null,
                    favorited = false,
                    onFavoriteToggle = {},
                    likesEnabled = false,
                    favoritesEnabled = false,
                ) {
                    HejtoCommentPrompt(text = "Komentarze są wyłączone dla tego wpisu")
                }
            }
        }
    }
}
