package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.profile.RankProgressUi
import pl.hejtownik.android.profile.onColorFor
import pl.hejtownik.android.profile.parseRgbHex
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
internal fun RankChip(rank: String, colorHex: String?, modifier: Modifier = Modifier) {
    val rgb = parseRgbHex(colorHex)
    val container = if (rgb != null) Color(0xFF000000.toInt() or rgb) else MaterialTheme.colorScheme.secondaryContainer
    val content = if (rgb != null) Color(0xFF000000.toInt() or onColorFor(rgb)) else MaterialTheme.colorScheme.onSecondaryContainer
    val spoken = stringResource(R.string.profile_rank_description, rank)
    Surface(modifier.clearAndSetSemantics { contentDescription = spoken }, shape = MaterialTheme.shapes.small, color = container, contentColor = content) {
        Text(
            text = rank,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RankProgressBlock(progress: RankProgressUi, modifier: Modifier = Modifier) {
    val labelDescription = stringResource(R.string.profile_rank_progress_label)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (progress.nextRank != null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.profile_rank_next_label),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                RankChip(rank = progress.nextRank, colorHex = progress.nextRankColorHex)
            }
        }
        if (progress.percent != null) {
            val percentText = stringResource(R.string.profile_rank_progress_percent, progress.percent)
            val spoken = stringResource(R.string.profile_rank_progress_description, labelDescription, progress.percent)
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = spoken },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LinearProgressIndicator(
                    progress = { progress.percent / 100f },
                    modifier = Modifier.weight(1f).height(8.dp),
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.widthIn(min = 40.dp),
                )
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ProfileRankPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RankChip(rank = "Lider", colorHex = "#B266FF")
                RankChip(rank = "Specjalista", colorHex = "#9fee03")
                RankChip(rank = "Nowicjusz", colorHex = "#1A237E")
                RankChip(rank = "Bez koloru", colorHex = null)
                RankProgressBlock(RankProgressUi(nextRank = "Lider", nextRankColorHex = "#B266FF", percent = 42))
            }
        }
    }
}
