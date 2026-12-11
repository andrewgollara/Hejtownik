package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.R
import pl.hejtownik.android.profile.ProfileView
import pl.hejtownik.core.repo.ProfileOrder
import pl.hejtownik.designsystem.component.HejtoFilterGroup
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

private val Views = ProfileView.entries
private val Orders = ProfileOrder.entries

internal fun ProfileView.labelRes(): Int = when (this) {
    ProfileView.Posts -> R.string.profile_view_posts
    ProfileView.CommentedPosts -> R.string.profile_view_commented
    ProfileView.LikedPosts -> R.string.profile_view_liked
    ProfileView.Comments -> R.string.profile_view_comments
}

internal fun ProfileOrder.labelRes(): Int = when (this) {
    ProfileOrder.Newest -> R.string.profile_order_newest
    ProfileOrder.Oldest -> R.string.profile_order_oldest
}

@Composable
fun ProfileViewSwitch(
    view: ProfileView,
    order: ProfileOrder,
    onViewChange: (ProfileView) -> Unit,
    onOrderChange: (ProfileOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HejtoSpacing.xs)) {
        HejtoFilterGroup(
            options = Views.map { stringResource(it.labelRes()) },
            selectedIndex = Views.indexOf(view),
            onSelect = { onViewChange(Views[it]) },
            groupLabel = stringResource(R.string.profile_view_group),
            contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin),
        )
        HejtoFilterGroup(
            options = Orders.map { stringResource(it.labelRes()) },
            selectedIndex = Orders.indexOf(order),
            onSelect = { onOrderChange(Orders[it]) },
            groupLabel = stringResource(R.string.profile_order_group),
            contentPadding = PaddingValues(horizontal = HejtoSpacing.screenMargin),
            quiet = true,
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ProfileViewSwitchPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ProfileViewSwitch(
                view = ProfileView.Comments,
                order = ProfileOrder.Oldest,
                onViewChange = {},
                onOrderChange = {},
                modifier = Modifier.padding(vertical = HejtoSpacing.m),
            )
        }
    }
}
