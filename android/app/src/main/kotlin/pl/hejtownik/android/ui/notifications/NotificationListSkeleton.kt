package pl.hejtownik.android.ui.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.component.HejtoSkeletonBlock
import pl.hejtownik.designsystem.component.HejtoSkeletonLine
import pl.hejtownik.designsystem.component.rememberHejtoShimmer
import pl.hejtownik.designsystem.theme.HejtoNotificationMetrics
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtownikTheme

private const val SkeletonRows = 6

@Composable
fun NotificationListSkeleton(modifier: Modifier = Modifier) {
    val shimmer = rememberHejtoShimmer()
    val line = MaterialTheme.shapes.extraSmall
    Column(modifier.fillMaxWidth().clearAndSetSemantics { }) {
        repeat(SkeletonRows) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.screenMargin, vertical = HejtoSpacing.m),
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
            ) {
                HejtoSkeletonBlock(Modifier.size(HejtoNotificationMetrics.avatar), CircleShape, shimmer)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
                    HejtoSkeletonLine(0.6f, HejtoStateMetrics.skeletonLine, line, shimmer)
                    HejtoSkeletonLine(0.9f, HejtoStateMetrics.skeletonLine, line, shimmer)
                    HejtoSkeletonLine(0.3f, HejtoStateMetrics.skeletonLine, line, shimmer)
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun NotificationListSkeletonPreview() {
    HejtownikTheme(dynamicColor = false) { Surface { NotificationListSkeleton() } }
}
