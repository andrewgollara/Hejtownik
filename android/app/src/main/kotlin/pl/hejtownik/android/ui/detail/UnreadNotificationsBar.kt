package pl.hejtownik.android.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.detail.UnreadBarUi
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.text.polishPluralString
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun UnreadNotificationsBar(
    bar: UnreadBarUi,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = polishPluralString(bar.remaining, R.string.unread_bar_one, R.string.unread_bar_few, R.string.unread_bar_many)
    val position = if (bar.position > 0) stringResource(R.string.unread_bar_position, bar.position, bar.total) else null
    val text = if (bar.notFound) stringResource(R.string.unread_bar_not_found) else count
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = listOfNotNull(text, position).joinToString(". ")
                    },
            )
            BarButton(HejtoIcons.ExpandLess, stringResource(R.string.unread_bar_previous), enabled = bar.canGoBack, onClick = onPrevious)
            BarButton(HejtoIcons.ExpandMore, stringResource(R.string.unread_bar_next), enabled = bar.remaining > 0, onClick = onNext)
            BarButton(HejtoIcons.Close, stringResource(R.string.unread_bar_dismiss), enabled = true, onClick = onDismiss)
        }
    }
}

@Composable
private fun BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.heightIn(min = MinTouchTarget).widthIn(min = MinTouchTarget)) {
        Icon(icon, contentDescription = description)
    }
}
