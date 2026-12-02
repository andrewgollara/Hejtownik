package pl.hejtownik.designsystem.component

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@StringRes
internal fun PostCardKind.labelRes(): Int? = when (this) {
    PostCardKind.Discussion -> null
    PostCardKind.Link -> R.string.ds_kind_link
    PostCardKind.Offer -> R.string.ds_kind_offer
    PostCardKind.Article -> R.string.ds_kind_article
}

@Composable
fun PostKindLabel(kind: PostCardKind, modifier: Modifier = Modifier) {
    val label = stringResource(kind.labelRes() ?: return)
    val spoken = stringResource(R.string.ds_kind_description, label)
    Surface(
        modifier = modifier.clearAndSetSemantics { contentDescription = spoken },
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.xs),
        )
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun PostKindLabelPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            androidx.compose.foundation.layout.Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(HejtoSpacing.s)) {
                for (kind in PostCardKind.entries) PostKindLabel(kind)
            }
        }
    }
}
