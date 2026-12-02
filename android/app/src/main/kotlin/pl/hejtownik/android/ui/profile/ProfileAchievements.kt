@file:OptIn(ExperimentalMaterial3Api::class)

package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import pl.hejtownik.android.R
import pl.hejtownik.android.profile.AchievementUi
import pl.hejtownik.android.profile.CalendarDate
import pl.hejtownik.designsystem.component.HejtoSheetDefaults
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

private const val COLLAPSED_COUNT = 4

private val RowIconSize = 48.dp
private val SheetIconSize = 96.dp

@Composable
internal fun AchievementsSection(achievements: List<AchievementUi>, isOwn: Boolean, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var openSlug by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (achievements.isEmpty()) {
                stringResource(R.string.profile_achievements_heading)
            } else {
                stringResource(R.string.profile_achievements_heading_count, achievements.size)
            },
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() },
        )
        if (achievements.isEmpty()) {
            Text(
                text = stringResource(if (isOwn) R.string.profile_achievements_empty_own else R.string.profile_achievements_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            val shown = if (expanded) achievements else achievements.take(COLLAPSED_COUNT)
            for (achievement in shown) {
                AchievementRow(achievement, onClick = { openSlug = achievement.slug })
            }
            if (achievements.size > COLLAPSED_COUNT) {
                TextButton(onClick = { expanded = !expanded }, modifier = Modifier.heightIn(min = MinTouchTarget)) {
                    Text(
                        if (expanded) {
                            stringResource(R.string.profile_achievements_show_less)
                        } else {
                            stringResource(R.string.profile_achievements_show_all, achievements.size)
                        },
                    )
                }
            }
        }
    }
    achievements.firstOrNull { it.slug == openSlug }?.let { open ->
        AchievementSheet(achievement = open, onDismiss = { openSlug = null })
    }
}

@Composable
private fun AchievementRow(achievement: AchievementUi, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val openLabel = stringResource(R.string.profile_achievement_open)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AchievementIcon(achievement, RowIconSize)
        Column(Modifier.weight(1f)) {
            Text(text = achievement.name, style = MaterialTheme.typography.titleSmall)
            achievement.description?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (achievement.count > 1) CountChip(achievement.count)
    }
}

@Composable
private fun CountChip(count: Int) {
    val spoken = stringResource(R.string.profile_achievement_count_description, count)
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.clearAndSetSemantics { contentDescription = spoken },
    ) {
        Text(
            text = stringResource(R.string.profile_achievement_count, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AchievementIcon(achievement: AchievementUi, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = achievement.name.take(1).uppercase(),
            style = if (size >= SheetIconSize) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
        )
        if (achievement.iconUrl != null) {
            AsyncImage(
                model = achievement.iconUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size),
            )
        }
    }
}

@Composable
internal fun AchievementSheet(achievement: AchievementUi, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = HejtoSheetDefaults.containerColor,
        tonalElevation = HejtoSheetDefaults.tonalElevation,
        scrimColor = HejtoSheetDefaults.scrimColor,
    ) {
        AchievementSheetContent(achievement, onClose = onDismiss)
    }
}

@Composable
internal fun AchievementSheetContent(achievement: AchievementUi, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val months = stringArrayResource(R.array.months_genitive)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AchievementIcon(achievement, SheetIconSize)
        Text(
            text = achievement.name,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() },
        )
        achievement.description?.let { Text(text = it, style = MaterialTheme.typography.bodyLarge) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.profile_achievement_earned_heading),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (achievement.earned.isEmpty()) {
                Text(text = stringResource(R.string.profile_achievement_no_date), style = MaterialTheme.typography.bodyMedium)
            } else {
                for (date in achievement.earned) {
                    Text(text = dateText(date, months), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        TextButton(onClick = onClose, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(stringResource(R.string.profile_achievement_close))
        }
        Spacer(Modifier.size(8.dp))
    }
}

@Composable
private fun dateText(date: CalendarDate, months: Array<String>): String =
    stringResource(R.string.profile_achievement_date, date.day, months.getOrElse(date.month - 1) { "" }, date.year.toString())

private val PreviewAchievements = listOf(
    AchievementUi("jesienne-wyzwania", "Jesienne wyzwania", "Za wykonanie jesiennego wyzwania w konkursie #jesiennewyzwania", null, 2, listOf(CalendarDate(2025, 11, 14), CalendarDate(2025, 11, 13))),
    AchievementUi("zagajacz", "Zagajacz", "Dodaj 50 komentarzy", null, 1, listOf(CalendarDate(2022, 10, 31))),
    AchievementUi("sylwester", "Sylwester 2025 z Hejto", null, null, 1, emptyList()),
)

@PreviewLightDark
@PreviewFontScale
@Composable
private fun AchievementsSectionPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AchievementsSection(PreviewAchievements, isOwn = false)
                AchievementsSection(emptyList(), isOwn = true)
            }
        }
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun AchievementSheetPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            AchievementSheetContent(PreviewAchievements.first(), onClose = {})
        }
    }
}
