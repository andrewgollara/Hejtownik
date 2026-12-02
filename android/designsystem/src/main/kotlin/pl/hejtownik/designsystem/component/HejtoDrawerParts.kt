package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

private val IndicatorWidth = HejtoSpacing.xs

private val IndicatorHeight = HejtoSpacing.xl

@Composable
fun HejtoDrawerSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = HejtoSpacing.xl, end = HejtoSpacing.l, top = HejtoSpacing.s, bottom = HejtoSpacing.xs)
            .semantics { heading() },
    )
}

@Composable
fun HejtoDrawerItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeDescription: String? = null,
) {
    val spoken = if (badgeText != null && badgeDescription != null) "$label, $badgeDescription" else label
    Box(modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.m)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = MinTouchTarget)
                .clip(CircleShape)
                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .padding(horizontal = HejtoSpacing.l, vertical = HejtoSpacing.s)
                .semantics(mergeDescendants = true) { contentDescription = spoken },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(HejtoSpacing.xl),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Bold else null,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (badgeText != null) {
                Badge(Modifier.clearAndSetSemantics {}) { Text(badgeText) }
            }
        }
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.CenterStart)

                    .offset(x = -HejtoSpacing.m)
                    .width(IndicatorWidth)
                    .heightIn(min = IndicatorHeight)
                    .clip(RoundedCornerShape(topEnd = IndicatorWidth, bottomEnd = IndicatorWidth))
                    .background(HejtoTheme.accent.accent)
                    .clearAndSetSemantics {},
            )
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoDrawerPartsPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                HejtoDrawerSectionTitle("Moje")
                HejtoDrawerItem("Profil", HejtoIcons.Person, selected = true, onClick = {})
                HejtoDrawerItem("Powiadomienia", HejtoIcons.Notifications, selected = false, onClick = {}, badgeText = "12", badgeDescription = "12 nieprzeczytanych")
                HejtoDrawerItem("Zapisane", HejtoIcons.Bookmark, selected = false, onClick = {})
            }
        }
    }
}
