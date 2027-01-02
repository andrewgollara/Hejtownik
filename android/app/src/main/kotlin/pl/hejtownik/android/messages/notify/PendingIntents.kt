package pl.hejtownik.android.messages.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.TaskStackBuilder
import pl.hejtownik.android.ConversationActivity
import pl.hejtownik.android.MainActivity
import pl.hejtownik.android.NotificationTargetActivity
import pl.hejtownik.android.messages.MessageMarkReadReceiver
import pl.hejtownik.android.messages.MessageReplyReceiver

class PendingIntents(private val context: Context) {

    fun create(spec: PendingIntentSpec): PendingIntent {
        require(spec.isPendingIntent) { "the shortcut's intent is not a PendingIntent" }
        return when (spec.kind) {
            PendingIntentKind.OpenConversation -> conversation(spec)
            PendingIntentKind.OpenReplies -> main(spec)
            PendingIntentKind.OpenApp -> app(spec)
            PendingIntentKind.OpenQuests -> app(spec)
            PendingIntentKind.OpenTarget -> target(spec)
            PendingIntentKind.Reply -> reply(spec)
            PendingIntentKind.MarkRead -> markRead(spec)
            PendingIntentKind.Bubble -> bubble(spec)
            PendingIntentKind.Shortcut -> error("unreachable: not a PendingIntent")
        }
    }

    fun shortcutIntent(spec: PendingIntentSpec): Intent {
        require(spec.kind == PendingIntentKind.Shortcut) { "not a shortcut spec" }
        return Intent(context, ConversationActivity::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_CONVERSATION, spec.conversation)
    }

    fun startShell() {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        context.startActivity(intent)
    }

    private fun conversation(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, ConversationActivity::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_CONVERSATION, spec.conversation)
        return TaskStackBuilder.create(context)
            .addNextIntentWithParentStack(intent)
            .getPendingIntent(REQUEST_CODE, FLAGS) ?: error("no PendingIntent for a conversation")
    }

    private fun main(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_OPEN, PendingIntentSpec.OPEN_NOTIFICATIONS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, REQUEST_CODE, intent, FLAGS)
    }

    private fun app(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, REQUEST_CODE, intent, FLAGS)
    }

    private fun target(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, NotificationTargetActivity::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_OPEN, spec.openWord)
            .putExtra(PendingIntentSpec.EXTRA_NAME, spec.openName)
        return PendingIntent.getActivity(context, REQUEST_CODE, intent, FLAGS)
    }

    private fun reply(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, MessageReplyReceiver::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_CONVERSATION, spec.conversation)
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, MUTABLE_REPLY_FLAGS)
    }

    private fun markRead(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, MessageMarkReadReceiver::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_CONVERSATION, spec.conversation)
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent, FLAGS)
    }

    private fun bubble(spec: PendingIntentSpec): PendingIntent {
        val intent = Intent(context, ConversationActivity::class.java)
            .setAction(spec.action)
            .setData(identity(spec))
            .putExtra(PendingIntentSpec.EXTRA_CONVERSATION, spec.conversation)
        return PendingIntent.getActivity(context, REQUEST_CODE, intent, MUTABLE_BUBBLE_FLAGS)
    }

    private fun identity(spec: PendingIntentSpec): Uri {
        val builder = Uri.Builder().scheme(PendingIntentSpec.SCHEME).authority(spec.identityHost)
        spec.identityPath?.let { builder.appendPath(it) }
        return builder.build()
    }

    private companion object {
        const val REQUEST_CODE = 0
        const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT


        const val MUTABLE_REPLY_FLAGS = PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT


        const val MUTABLE_BUBBLE_FLAGS = PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    }
}
