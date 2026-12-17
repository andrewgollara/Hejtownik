package pl.hejtownik.android.ui.settings

import android.content.Context
import androidx.annotation.StringRes
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.AboutViewModel
import pl.hejtownik.android.settings.VersionTap
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm

@Composable
internal fun VersionTapHost(
    modifier: Modifier = Modifier,
    viewModel: AboutViewModel = koinViewModel(),
    @StringRes unlockedMessage: Int = R.string.about_elite_unlocked,
    content: @Composable (onVersionTap: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current

    var rewarding by rememberSaveable { mutableStateOf(false) }

    var toast by remember { mutableStateOf<Toast?>(null) }
    val onVersionTap = remember(viewModel, context, haptics, unlockedMessage) {
        {
            fun say(text: String) {
                toast?.cancel()
                toast = Toast.makeText(context, text, Toast.LENGTH_SHORT).also { it.show() }
            }
            when (val tap = viewModel.onVersionTap()) {
                VersionTap.Quiet -> Unit

                is VersionTap.Countdown -> {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    say(countdownText(context, tap.remaining))
                }
                VersionTap.Unlocked -> {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    say(context.getString(unlockedMessage))
                    rewarding = true
                }
                VersionTap.AlreadyUnlocked -> say(context.getString(R.string.about_elite_already_unlocked))
            }
        }
    }
    Box(modifier) {
        content(onVersionTap)
        if (rewarding) LoreRewardBurst(onStarted = {}, onFinished = { rewarding = false })
    }
}

private fun countdownText(context: Context, remaining: Int): String {
    val resId = when (PolishPlural.form(remaining)) {
        PolishPluralForm.One -> R.string.settings_hidden_countdown_one
        PolishPluralForm.Few -> R.string.settings_hidden_countdown_few
        PolishPluralForm.Many -> R.string.settings_hidden_countdown_many
    }
    return context.getString(resId, remaining.toString())
}
