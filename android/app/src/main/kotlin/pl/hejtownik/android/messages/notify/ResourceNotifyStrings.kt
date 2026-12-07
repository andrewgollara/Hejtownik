package pl.hejtownik.android.messages.notify

import android.content.Context
import pl.hejtownik.android.R
import pl.hejtownik.designsystem.text.PolishPlural
import pl.hejtownik.designsystem.text.PolishPluralForm

class ResourceNotifyStrings(context: Context) : NotifyStrings {
    private val appContext = context.applicationContext

    override val newMessage: String get() = appContext.getString(R.string.notify_new_message)
    override val newMessages: String get() = appContext.getString(R.string.notify_new_messages)
    override val newReply: String get() = appContext.getString(R.string.notify_new_reply)
    override val newReplies: String get() = appContext.getString(R.string.notify_new_replies)

    override val shortcutLabel: String get() = appContext.getString(R.string.notify_shortcut_label)
    override val testBubbleLine: String get() = appContext.getString(R.string.notify_test_bubble_line)
    override val replyAction: String get() = appContext.getString(R.string.notify_action_reply)
    override val replyInputLabel: String get() = appContext.getString(R.string.notify_action_reply_hint)
    override val markReadAction: String get() = appContext.getString(R.string.notify_action_mark_read)
    override val openAction: String get() = appContext.getString(R.string.notify_action_open)
    override val notSent: String get() = appContext.getString(R.string.notify_not_sent)
    override val notConfirmed: String get() = appContext.getString(R.string.notify_not_confirmed)
    override fun notSentWith(reply: String): String = appContext.getString(R.string.notify_not_sent_with, reply)
    override fun notConfirmedWith(reply: String): String = appContext.getString(R.string.notify_not_confirmed_with, reply)

    override fun repliesCount(count: Int): String {
        val resource = when (PolishPlural.form(count)) {
            PolishPluralForm.One -> R.string.notify_replies_count_one
            PolishPluralForm.Few -> R.string.notify_replies_count_few
            PolishPluralForm.Many -> R.string.notify_replies_count_many
        }
        return appContext.getString(resource, count.toString())
    }
}
