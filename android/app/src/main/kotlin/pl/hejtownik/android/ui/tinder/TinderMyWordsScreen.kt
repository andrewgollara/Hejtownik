package pl.hejtownik.android.ui.tinder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.tinder.TinderMyWordsState
import pl.hejtownik.android.tinder.TinderMyWordsViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.messages.SecureMessagesWindow
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun TinderMyWordsScreen(onBack: () -> Unit, modifier: Modifier = Modifier, viewModel: TinderMyWordsViewModel = koinViewModel()) {
    SecureMessagesWindow()
    val state by viewModel.state.collectAsStateWithLifecycle()
    TinderMyWordsContent(state = state, onExclude = viewModel::exclude, onBack = onBack, modifier = modifier)
}

@Composable
fun TinderMyWordsContent(state: TinderMyWordsState, onExclude: (String) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Scaffold(modifier = modifier, snackbarHost = { ShellSnackbarHost() }, topBar = { HejtoDetailTopBar(title = stringResource(R.string.tinder_words_title), onBack = onBack) }) { inner ->
        Column(
            modifier = Modifier.padding(inner).fillMaxSize().verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Text(stringResource(R.string.tinder_words_note), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.loaded && state.words.isEmpty()) {
                Text(stringResource(R.string.tinder_words_empty), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = HejtoSpacing.l))
            }
            for (word in state.words) {
                val description = stringResource(R.string.tinder_words_exclude_description, word.text)
                Row(Modifier.fillMaxWidth().heightIn(min = MinTouchTarget), verticalAlignment = Alignment.CenterVertically) {
                    Text(word.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onExclude(word.stem) }, modifier = Modifier.heightIn(min = MinTouchTarget).semantics { contentDescription = description }) {
                        Text(stringResource(R.string.tinder_words_exclude))
                    }
                }
            }
        }
    }
}
