@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun HejtoProgressButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true,
    loadingDescription: String = stringResource(R.string.ds_in_progress),
) {

    val colors = if (loading) {
        ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.primary,
            disabledContentColor = MaterialTheme.colorScheme.onPrimary,
        )
    } else {
        ButtonDefaults.buttonColors()
    }
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        colors = colors,
        modifier = modifier
            .heightIn(min = MinTouchTarget)
            .semantics { if (loading) stateDescription = loadingDescription },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {

                if (LocalSheepThrobbers.current) {

                    Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                        HejtoSheep(Modifier.requiredSize(24.dp * SheepMetrics.ThrobberScale), size = 24.dp * SheepMetrics.ThrobberScale)
                    }
                } else {
                    LoadingIndicator(modifier = Modifier.size(24.dp), color = LocalContentColor.current)
                }
            }
            Text(text)
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoProgressButtonPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                HejtoProgressButton(text = "Zaloguj się", onClick = {}, modifier = Modifier.fillMaxWidth(0.5f))
                HejtoProgressButton(text = "Zaloguj się", onClick = {}, loading = true, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
