package pl.hejtownik.android.ui.media

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.designsystem.theme.MinTouchTarget

val LocalEmbedPolicy = compositionLocalOf { EmbedPolicy.Ask }

@Composable
fun EmbedAsk(providerLabel: String, onPlay: () -> Unit, onOpenExternal: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(R.string.media_embed_ask_title, providerLabel), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.media_embed_ask_body), style = MaterialTheme.typography.bodyMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onPlay, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.media_embed_ask_play)) }
            TextButton(onClick = onOpenExternal, modifier = Modifier.heightIn(min = MinTouchTarget)) { Text(stringResource(R.string.media_open_external)) }
        }
    }
}
