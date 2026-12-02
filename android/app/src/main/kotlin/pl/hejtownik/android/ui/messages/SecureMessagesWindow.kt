package pl.hejtownik.android.ui.messages

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import pl.hejtownik.android.messages.messagesAreSecure
import pl.hejtownik.android.ui.SecureWindowWhile

@Composable
fun SecureMessagesWindow() {
    SecureWindowWhile(messagesAreSecure(LocalContext.current))
}
