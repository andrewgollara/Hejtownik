@file:OptIn(ExperimentalLayoutApi::class)

package pl.hejtownik.android.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.designsystem.text.compactCount
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun RelationButtons(
    followed: Boolean,
    blocked: Boolean,
    followLabel: String,
    followingLabel: String,
    blockLabel: String,
    unblockLabel: String,
    onFollowToggle: (wantsFollowed: Boolean) -> Unit,
    onBlockToggle: (wantsBlocked: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (followed) {
            FilledTonalButton(onClick = { onFollowToggle(false) }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(followingLabel) }
        } else {
            Button(onClick = { onFollowToggle(true) }, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(followLabel) }
        }
        OutlinedButton(onClick = { onBlockToggle(!blocked) }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(if (blocked) unblockLabel else blockLabel)
        }
    }
}

@Composable
fun LabeledCount(count: Int, label: String, modifier: Modifier = Modifier) {
    val spoken = stringResource(R.string.count_with_label, label, count.toString())
    Column(modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Text(text = compactCount(count), style = MaterialTheme.typography.titleLarge)
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun BadgeLabel(text: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun RelationPartsPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RelationButtons(
                    followed = false, blocked = false,
                    followLabel = "Obserwuj", followingLabel = "Obserwujesz", blockLabel = "Zablokuj", unblockLabel = "Odblokuj",
                    onFollowToggle = {}, onBlockToggle = {},
                )
                RelationButtons(
                    followed = true, blocked = true,
                    followLabel = "Obserwuj", followingLabel = "Obserwujesz", blockLabel = "Zablokuj", unblockLabel = "Odblokuj",
                    onFollowToggle = {}, onBlockToggle = {},
                )
                LabeledCount(count = 3123, label = "Wpisy")
                BadgeLabel("Zweryfikowany")
            }
        }
    }
}
