package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.theme.HejtownikTheme

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoChatBubblePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column {
                HejtoChatDayLabel("Dzisiaj")
                HejtoChatBubble(mine = false, time = "10:41") { Text("Hej! Widziałaś nowy wpis o Kotlinie?") }
                HejtoChatBubble(mine = true, time = "10:43") { Text("Tak, świetny. Dzięki za link!") }
                HejtoChatBubble(mine = true, state = ChatBubbleState.Sending) { Text("Wysyłam…") }
                HejtoChatBubble(mine = true, state = ChatBubbleState.Failed, failureText = "brak połączenia", onRetry = {}) { Text("Ta wiadomość nie wyszła") }
            }
        }
    }
}
