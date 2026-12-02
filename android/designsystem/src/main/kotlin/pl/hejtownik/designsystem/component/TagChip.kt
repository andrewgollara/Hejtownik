package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick as semanticsOnClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun TagChip(
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onClickLabel: String? = null,
) {
    SuggestionChip(
        onClick = onClick,
        label = { Text(stringResource(R.string.ds_tag_label, tag)) },

        modifier = if (onClickLabel != null) modifier.semantics { semanticsOnClick(label = onClickLabel, action = null) } else modifier,
    )
}

@Composable
fun HejtoRemovableTagChip(
    tag: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HejtoRemovableChip(
        label = stringResource(R.string.ds_tag_label, tag),
        description = stringResource(R.string.ds_remove_tag, tag),
        onRemove = onRemove,
        modifier = modifier,
    )
}

@Composable
fun HejtoRemovableChip(
    label: String,
    description: String,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AssistChip(
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = {
            Icon(
                imageVector = HejtoIcons.Close,
                contentDescription = null,
                modifier = Modifier.size(AssistChipDefaults.IconSize),
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
            trailingIconContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        border = null,
        modifier = modifier.semantics { contentDescription = description },
    )
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun TagChipPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(Modifier.padding(HejtoSpacing.s), horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                TagChip(tag = "programowanie", onClick = {})
                TagChip(tag = "kotlin", onClick = {})
                HejtoRemovableTagChip(tag = "android", onRemove = {})
            }
        }
    }
}
