package pl.hejtownik.android.messages.notify

internal object TestNotifyStrings : NotifyStrings {
    override val newMessage = "Nowa wiadomość"
    override val newMessages = "Nowe wiadomości"
    override val newReply = "Nowa odpowiedź"
    override val newReplies = "Nowe odpowiedzi"
    override fun repliesCount(count: Int) = "$count nowych odpowiedzi"
    override val shortcutLabel = "Rozmowa"
    override val testBubbleLine = "Testowy dymek"
    override val replyAction = "Odpowiedz"
    override val replyInputLabel = "Twoja odpowiedź"
    override val markReadAction = "Oznacz jako przeczytane"
    override val openAction = "Otwórz"
    override val notSent = "Nie wysłano"
    override val notConfirmed = "Nie wiadomo, czy wysłano"
    override fun notSentWith(reply: String) = "Nie wysłano: $reply"
    override fun notConfirmedWith(reply: String) = "Nie wiadomo, czy wysłano: $reply"
}
