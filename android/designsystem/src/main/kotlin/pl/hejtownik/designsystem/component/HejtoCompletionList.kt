package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

data class CompletionRowUi(
    val key: String,
    val title: String,
    val subtitle: String?,
    val showAvatar: Boolean,
    val avatarUrl: String?,
    val description: String,
    val actionLabel: String,
)

private const val VisibleRows = 4.5f

@Composable
fun HejtoCompletionList(
    rows: List<CompletionRowUi>,
    highlighted: Int,
    onPick: (Int) -> Unit,
    listDescription: String,
    modifier: Modifier = Modifier,
) {
    if (rows.isEmpty()) return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = listDescription
            },
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .heightIn(max = MinTouchTarget * VisibleRows)
                .verticalScroll(rememberScrollState())
                .focusProperties { canFocus = false },
        ) {
            rows.forEachIndexed { index, row ->
                CompletionRow(row, selected = index == highlighted, onClick = { onPick(index) })
            }
        }
    }
}

@Composable
private fun CompletionRow(row: CompletionRowUi, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClickLabel = row.actionLabel, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = row.description
                this.selected = selected
            }
            .heightIn(min = MinTouchTarget)
            .padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
    ) {
        if (row.showAvatar) Avatar(imageUrl = row.avatarUrl, name = row.title, size = 40.dp, decorative = true)
        Column(Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            row.subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoCompletionListPreview() {
    HejtownikTheme {
        Surface {
            Column(Modifier.padding(HejtoSpacing.m)) {
                HejtoCompletionList(
                    rows = listOf(
                        CompletionRowUi("1", "Alicja", "Lider", true, null, "Alicja, Lider", "Wstaw @Alicja"),
                        CompletionRowUi("2", "Alan_K", "Tytan", true, null, "Alan_K, Tytan", "Wstaw @Alan_K"),
                    ),
                    highlighted = 0,
                    onPick = {},
                    listDescription = "Podpowiedzi: 2",
                )
            }
        }
    }
}
