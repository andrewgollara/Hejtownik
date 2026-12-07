package pl.hejtownik.android.messages.notify

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.LocusIdCompat
import androidx.core.graphics.drawable.IconCompat
import pl.hejtownik.android.R
import pl.hejtownik.android.messages.MessageCandidate
import pl.hejtownik.android.messages.NotificationCanceller
import pl.hejtownik.android.messages.PollNotifier
import pl.hejtownik.android.messages.ReceiverNotifier
import pl.hejtownik.android.settings.MessageTextMode

class NotificationAdapter(
    context: Context,
    private val channels: NotificationChannels,
    private val strings: NotifyStrings,
    private val pendingIntents: PendingIntents,
    private val shortcuts: ShortcutStore,

    private val bubblesEnabled: () -> Boolean,
    private val sdk: Int = Build.VERSION.SDK_INT,
) : PollNotifier, NotificationCanceller, ReceiverNotifier {

    private val appContext = context.applicationContext
    private val manager = NotificationManagerCompat.from(appContext)

    override fun announceMessage(candidate: MessageCandidate, mode: MessageTextMode) {
        if (!manager.areNotificationsEnabled()) return
        channels.ensure()
        val active = activeConversation(candidate.conversationUuid)
        val spec = buildMessageSpec(candidate, mode, strings, alreadyShown = active != null, bubbles = BubbleContext(sdk, bubblesEnabled())) ?: return
        val me = Person.Builder().setName(appContext.getString(R.string.notify_me)).build()
        val style = NotificationCompat.MessagingStyle(me)
        val next = StyledLine(spec.lineText, spec.whenMillis ?: System.currentTimeMillis(), spec.personKey)
        val previous = active?.notification?.let(NotificationCompat.MessagingStyle::extractMessagingStyleFromNotification)
            ?.messages?.map { StyledLine(it.text.toString(), it.timestamp, it.person?.key.orEmpty()) }.orEmpty()
        for (line in mergeLines(previous, next)) {

            style.addMessage(NotificationCompat.MessagingStyle.Message(line.text, line.whenMillis ?: 0L, if (line.isOwn) me else person(line.personKey)))
        }
        val builder = NotificationCompat.Builder(appContext, spec.channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(spec.personName)
            .setContentText(spec.lineText)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(spec.autoCancel)
            .setOnlyAlertOnce(spec.onlyAlertOnce)
            .setGroup(spec.group)
            .setWhen(next.whenMillis ?: System.currentTimeMillis())
            .setVisibility(visibility(spec.visibility))
            .setPublicVersion(spec.publicText?.let { publicVersion(spec.channel, it) })
            .setContentIntent(pendingIntents.create(spec.contentIntent))
        decorate(builder, spec)
        post(spec.tag, spec.id, builder.build())
        updateSummary()
    }

    fun postTestBubble(): Boolean {
        if (!manager.areNotificationsEnabled()) return false
        val spec = buildTestBubbleSpec(sdk, strings) ?: return false
        channels.ensure()
        val me = Person.Builder().setName(appContext.getString(R.string.notify_me)).build()
        val style = NotificationCompat.MessagingStyle(me)
        val now = System.currentTimeMillis()
        style.addMessage(NotificationCompat.MessagingStyle.Message(spec.lineText, now, person(spec.personKey)))
        val builder = NotificationCompat.Builder(appContext, spec.channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(spec.personName)
            .setContentText(spec.lineText)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(spec.autoCancel)
            .setGroup(spec.group)
            .setWhen(now)
            .setContentIntent(pendingIntents.create(spec.contentIntent))
        decorate(builder, spec)
        post(spec.tag, spec.id, builder.build())
        updateSummary()
        return true
    }

    private fun decorate(builder: NotificationCompat.Builder, spec: MessageNotificationSpec, extra: List<NotificationCompat.Action> = emptyList()) {
        spec.actions.forEach { builder.addAction(action(it)) }
        extra.forEach { builder.addAction(it) }
        val shortcut = spec.shortcut
        val bubble = spec.bubble
        if (shortcut != null && bubble != null) {
            ShortcutPolicy.pushWithPrune(shortcuts, shortcut)
            builder.setShortcutId(shortcut.id).setLocusId(LocusIdCompat(shortcut.id))
            builder.setBubbleMetadata(
                NotificationCompat.BubbleMetadata.Builder(pendingIntents.create(bubble.intent), IconCompat.createWithResource(appContext, R.drawable.ic_notification))
                    .setDesiredHeight(bubble.desiredHeightDp)
                    .setAutoExpandBubble(bubble.autoExpand)
                    .setSuppressNotification(bubble.suppressNotification)
                    .build(),
            )
        }
    }

    private fun action(spec: NotificationActionSpec): NotificationCompat.Action {
        val builder = NotificationCompat.Action.Builder(R.drawable.ic_notification, spec.label, pendingIntents.create(spec.intent))
            .setShowsUserInterface(false)
            .setAuthenticationRequired(spec.authenticationRequired)
        when (spec.kind) {
            NotificationActionKind.Reply -> builder
                .addRemoteInput(RemoteInput.Builder(requireNotNull(spec.remoteInputKey)).setLabel(spec.remoteInputLabel).build())
                .setAllowGeneratedReplies(spec.allowGeneratedReplies)
                .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            NotificationActionKind.MarkRead -> builder.setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
        }
        return builder.build()
    }

    override fun reply(conversation: String, outcome: ReplyOutcome, mode: MessageTextMode) {
        val repost = repostFor(outcome, mode, strings)
        if (repost == ReplyRepost.None) {
            cancelConversation(conversation)
            return
        }
        val active = activeConversation(conversation)?.notification
        val style = active?.let(NotificationCompat.MessagingStyle::extractMessagingStyleFromNotification)
        val sender = style?.messages?.lastOrNull { it.person?.key != null && it.person?.key != style.user.key }?.person?.key
        val spec = sender?.let { buildMessageSpec(MessageCandidate(conversation, "", it, null, null), mode, strings, alreadyShown = true, bubbles = BubbleContext(sdk, bubblesEnabled())) }
        if (style == null || spec == null) {
            cancelConversation(conversation)
            return
        }
        val now = System.currentTimeMillis()
        val openAction = if (repost is ReplyRepost.Failed && repost.offerOpen) {
            listOf(NotificationCompat.Action.Builder(R.drawable.ic_notification, strings.openAction, pendingIntents.create(spec.contentIntent)).setShowsUserInterface(true).build())
        } else {
            emptyList()
        }
        when (repost) {
            is ReplyRepost.Sent -> repost.ownLine?.let { style.addMessage(NotificationCompat.MessagingStyle.Message(it, now, style.user)) }
            is ReplyRepost.Failed -> style.addMessage(NotificationCompat.MessagingStyle.Message(repost.line, now, style.user))
            ReplyRepost.Unchanged, ReplyRepost.None -> Unit
        }
        val builder = NotificationCompat.Builder(appContext, spec.channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(spec.personName)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(spec.autoCancel)
            .setOnlyAlertOnce(true)
            .setGroup(spec.group)
            .setWhen(now)
            .setVisibility(visibility(spec.visibility))
            .setPublicVersion(spec.publicText?.let { publicVersion(spec.channel, it) })
            .setContentIntent(pendingIntents.create(spec.contentIntent))
        decorate(builder, spec, openAction)
        post(spec.tag, spec.id, builder.build())
        updateSummary()
    }

    override fun cancelConversation(conversation: String) {
        manager.cancel(conversation, NotificationIds.MESSAGE_ID)
        updateSummary()
    }

    override fun announceReplies(items: List<ReplyItem>, mode: MessageTextMode) {
        if (!manager.areNotificationsEnabled()) return
        channels.ensure()
        val spec = buildRepliesSpec(items, mode, strings) ?: return
        val builder = NotificationCompat.Builder(appContext, spec.channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(spec.title)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
            .setAutoCancel(true)
            .setVisibility(visibility(spec.visibility))
            .setPublicVersion(spec.publicText?.let { publicVersion(spec.channel, it) })
            .setContentIntent(pendingIntents.create(spec.contentIntent))
        spec.text?.let { builder.setContentText(it).setStyle(NotificationCompat.BigTextStyle().bigText(it)) }
        if (spec.lines.isNotEmpty()) {
            val inbox = NotificationCompat.InboxStyle()
            spec.lines.forEach(inbox::addLine)
            builder.setStyle(inbox)
        }
        post(null, spec.id, builder.build())
    }

    override fun cancelNotifications() {
        for (active in manager.activeNotifications) {
            val channel = active.notification.channelId
            if (channel == NotificationIds.CHANNEL_MESSAGES || channel == NotificationIds.CHANNEL_REPLIES) manager.cancel(active.tag, active.id)
        }
    }

    private fun activeConversation(uuid: String): StatusBarNotification? =
        manager.activeNotifications.firstOrNull { it.id == NotificationIds.MESSAGE_ID && it.tag == uuid }

    private fun updateSummary() {

        val count = manager.activeNotifications.count { it.id == NotificationIds.MESSAGE_ID && it.tag != TEST_BUBBLE_CONVERSATION }
        if (!needsGroupSummary(count)) {
            manager.cancel(NotificationIds.SUMMARY_ID)
            return
        }
        val summary = NotificationCompat.Builder(appContext, NotificationIds.CHANNEL_MESSAGES)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(strings.newMessages)
            .setStyle(NotificationCompat.InboxStyle().setSummaryText(strings.newMessages))
            .setGroup(NotificationIds.GROUP_MESSAGES)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion(NotificationIds.CHANNEL_MESSAGES, strings.newMessages))
            .build()
        post(null, NotificationIds.SUMMARY_ID, summary)
    }

    private fun publicVersion(channel: String, text: String) = NotificationCompat.Builder(appContext, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(text)
        .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        .build()

    private fun person(key: String): Person = Person.Builder().setName("@$key").setKey(key).build()

    private fun visibility(visibility: NotificationVisibility): Int =
        if (visibility == NotificationVisibility.Public) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE

    @SuppressLint("MissingPermission")
    private fun post(tag: String?, id: Int, notification: android.app.Notification) {
        if (tag == null) manager.notify(id, notification) else manager.notify(tag, id, notification)
    }
}
