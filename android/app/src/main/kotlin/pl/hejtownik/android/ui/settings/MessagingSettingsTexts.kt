package pl.hejtownik.android.ui.settings

import androidx.annotation.StringRes
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.MessageTextMode
import pl.hejtownik.android.settings.PollInterval

@get:StringRes
internal val MessageTextMode.labelRes: Int
    get() = when (this) {
        MessageTextMode.Always -> R.string.settings_messages_text_always
        MessageTextMode.HiddenOnLockScreen -> R.string.settings_messages_text_hidden
        MessageTextMode.Never -> R.string.settings_messages_text_never
    }

@get:StringRes
internal val MessageTextMode.lineRes: Int
    get() = when (this) {
        MessageTextMode.Always -> R.string.settings_messages_text_always_line
        MessageTextMode.HiddenOnLockScreen -> R.string.settings_messages_text_hidden_line
        MessageTextMode.Never -> R.string.settings_messages_text_never_line
    }

@get:StringRes
internal val MessageTextMode.captionRes: Int
    get() = when (this) {
        MessageTextMode.Always -> R.string.settings_messages_text_always_hint
        MessageTextMode.HiddenOnLockScreen -> R.string.settings_messages_text_hidden_hint
        MessageTextMode.Never -> R.string.settings_messages_text_never_hint
    }

internal val TextModeChoices: List<MessageTextMode> = listOf(MessageTextMode.Always, MessageTextMode.HiddenOnLockScreen, MessageTextMode.Never)

@get:StringRes
internal val PollInterval.labelRes: Int
    get() = when (this) {
        PollInterval.Quarter -> R.string.settings_messages_interval_15
        PollInterval.Half -> R.string.settings_messages_interval_30
        PollInterval.Hour -> R.string.settings_messages_interval_60
        PollInterval.TwoHours -> R.string.settings_messages_interval_120
    }
