package pl.hejtownik.android.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import pl.hejtownik.android.R
import pl.hejtownik.android.mute.MuteMatch
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun mutedRowText(match: MuteMatch): String =
    stringResource(if (match.isTag) R.string.mute_row_tag else R.string.mute_row_word, match.entry)

@Composable
fun mutedCountText(count: Int): String = stringResource(
    when (PolishPlural.form(count)) {
        PolishPluralForm.One -> R.string.mute_hidden_one
        PolishPluralForm.Few -> R.string.mute_hidden_few
        PolishPluralForm.Many -> R.string.mute_hidden_many
    },
    count.toString(),
)

@Composable
fun MutedPostRow(match: MuteMatch, onReveal: () -> Unit, modifier: Modifier = Modifier) {
    val text = mutedRowText(match)
    val described = stringResource(R.string.mute_row_show_described, match.entry)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(
            modifier = Modifier.padding(start = HejtoSpacing.l, end = HejtoSpacing.s).heightIn(min = MinTouchTarget),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(vertical = HejtoSpacing.s),
            )
            TextButton(
                onClick = onReveal,
                modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = described },
            ) {
                Text(stringResource(R.string.mute_row_show))
            }
        }
    }
}

@Composable
fun MutedCountLine(count: Int, modifier: Modifier = Modifier) {
    Text(
        text = mutedCountText(count),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(vertical = HejtoSpacing.xs),
    )
}

@Composable
fun MutedPausedRow(onContinue: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = HejtoSpacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.mute_paused),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        )
        TextButton(onClick = onContinue, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.mute_continue))
        }
    }
}
