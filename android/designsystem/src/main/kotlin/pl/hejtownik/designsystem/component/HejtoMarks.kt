package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme

private const val EX_SPONSOR_ALPHA = 0.45f

@Composable
fun SponsorMark(exSponsor: Boolean, modifier: Modifier = Modifier, decorative: Boolean = false, style: TextStyle = MaterialTheme.typography.titleSmall) {
    val description = stringResource(if (exSponsor) R.string.ds_ex_sponsor else R.string.ds_sponsor)
    Text(
        text = stringResource(R.string.ds_sponsor_glyph),
        style = style,
        maxLines = 1,
        modifier = modifier
            .alpha(if (exSponsor) EX_SPONSOR_ALPHA else 1f)
            .clearAndSetSemantics {
                if (!decorative) {
                    contentDescription = description
                    role = Role.Image
                }
            },
    )
}

@Composable
fun VerifiedMark(modifier: Modifier = Modifier, decorative: Boolean = false, size: Dp = 20.dp) {
    val description = stringResource(R.string.ds_verified)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primary)
            .clearAndSetSemantics {
                if (!decorative) {
                    contentDescription = description
                    role = Role.Image
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = HejtoIcons.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size * 0.7f),
        )
    }
}

@Composable
fun HejtoAuthorName(
    name: String,
    sponsor: Boolean,
    exSponsor: Boolean,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
) {
    if (!sponsor && !exSponsor) {
        Text(text = name, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(text = name, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))

        SponsorMark(exSponsor = !sponsor, style = style)
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoMarksPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                VerifiedMark()
                HejtoAuthorName("user_09", sponsor = true, exSponsor = false, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                HejtoAuthorName("byly_sponsor", sponsor = false, exSponsor = true, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                HejtoAuthorName("zwykly", sponsor = false, exSponsor = false, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                HejtoAuthorName(
                    "bardzo_dlugi_pseudonim_ktory_nie_miesci_sie_w_jednej_linii_na_ekranie",
                    sponsor = true, exSponsor = false, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                )
            }
        }
    }
}
