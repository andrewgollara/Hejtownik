@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
fun HejtoLoadingIndicator(modifier: Modifier = Modifier) {
    val label = stringResource(R.string.ds_loading)
    if (LocalSheepThrobbers.current) {
        Box(
            modifier = modifier
                .defaultMinSize(SheepMetrics.throbber, SheepMetrics.throbber)
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
                },
            contentAlignment = Alignment.Center,
        ) {
            HejtoSheep(size = SheepMetrics.throbber)
        }
        return
    }
    LoadingIndicator(
        modifier = modifier.semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate
        },
    )
}

@PreviewLightDark
@Composable
private fun HejtoLoadingIndicatorPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface { HejtoLoadingIndicator(Modifier.padding(16.dp)) }
    }
}
