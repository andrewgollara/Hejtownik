package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

data class PollOptionUi(val num: Int, val title: String, val votes: Int, val percent: Int)

data class PollUi(
    val uuid: String,
    val title: String,
    val options: List<PollOptionUi>,
    val totalVotes: Int,
    val userVote: Int? = null,
    val closed: Boolean = false,
    val voting: Boolean = false,
) {
    val showsResults: Boolean get() = userVote != null || closed
}

@Composable
fun HejtoPoll(
    poll: PollUi,
    onVote: (option: Int) -> Unit,
    modifier: Modifier = Modifier,
    loginHint: String? = null,
) {
    val canVote = !poll.showsResults && !poll.voting
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s)) {
        if (poll.title.isNotBlank()) {
            Text(text = poll.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
        for (option in poll.options) {
            PollOptionRow(option = option, poll = poll, enabled = canVote, onClick = { onVote(option.num) })
        }
        Text(
            text = stringResource(R.string.ds_poll_total, poll.totalVotes),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (poll.closed) {
            Text(stringResource(R.string.ds_poll_closed), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (loginHint != null && !poll.showsResults) {
            Text(loginHint, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun PollOptionRow(option: PollOptionUi, poll: PollUi, enabled: Boolean, onClick: () -> Unit) {
    val mine = poll.userVote == option.num
    val shape = RoundedCornerShape(HejtoSpacing.m)
    val yourVote = stringResource(R.string.ds_poll_your_vote)
    val spoken = if (poll.showsResults) stringResource(R.string.ds_poll_option_result, option.title, option.percent) else option.title
    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MinTouchTarget)
            .clip(shape)
            .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = spoken
                if (mine) stateDescription = yourVote
            },
    ) {
        Box(Modifier.fillMaxWidth()) {
            if (poll.showsResults) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(option.percent.coerceIn(0, 100) / 100f)
                        .background(if (mine) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = HejtoSpacing.m, vertical = HejtoSpacing.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
            ) {
                Text(
                    text = option.title,
                    style = if (mine) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (poll.showsResults) {
                    Text(
                        text = stringResource(R.string.ds_poll_percent, option.percent),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
