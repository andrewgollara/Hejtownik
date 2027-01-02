package pl.hejtownik.android.ui.commandcenter

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import pl.hejtownik.android.R
import pl.hejtownik.android.commandcenter.StreamFilter
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CommandCenterBottomBar(
    userPaused: Boolean,
    refreshing: Boolean,
    onRefresh: () -> Unit,
    onTogglePause: () -> Unit,
    filter: StreamFilter?,
    onFilter: (StreamFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val group = stringResource(R.string.command_center_bar_group)
    Surface(modifier.fillMaxWidth().semantics { contentDescription = group }, color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = HejtoSpacing.xs) {
        Column(Modifier.padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.xs), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
            if (filter != null) StreamFilterChips(filter, onFilter)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.xs)) {
                OutlinedButton(onClick = onRefresh, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Icon(HejtoIcons.Restart, contentDescription = null)
                    Text(
                        stringResource(if (refreshing) R.string.command_center_bar_refreshing else R.string.command_center_bar_refresh),
                        modifier = Modifier.padding(start = HejtoSpacing.s),
                    )
                }
                TextButton(onClick = onTogglePause, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(stringResource(if (userPaused) R.string.command_center_resume else R.string.command_center_pause))
                }
            }
        }
    }
}
