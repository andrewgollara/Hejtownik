package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.settings.MessagingSettings

enum class BubbleLink(val opensSystemBubbleSettings: Boolean = false, val opensSystemNotificationSettings: Boolean = false) {
    PlatformTooOld,
    MessagesOff,
    BubblesSwitchOff,
    NotificationsBlocked(opensSystemNotificationSettings = true),
    ChannelOff(opensSystemNotificationSettings = true),
    SystemBubblesOff(opensSystemBubbleSettings = true),
    SystemBubblesSelectedOnly(opensSystemBubbleSettings = true),
    Ready,
}

object BubbleDiagnosis {
    fun firstMissing(sdk: Int, settings: MessagingSettings, system: SystemNotificationStatus): BubbleLink = when {
        !BubblePolicy.available(sdk) -> BubbleLink.PlatformTooOld
        !settings.messagingEnabledByUser -> BubbleLink.MessagesOff
        !settings.bubblesEnabled -> BubbleLink.BubblesSwitchOff
        else -> firstMissingForTest(sdk, system)
    }

    fun firstMissingForTest(sdk: Int, system: SystemNotificationStatus): BubbleLink = when {
        !BubblePolicy.available(sdk) -> BubbleLink.PlatformTooOld
        !system.appAllowed -> BubbleLink.NotificationsBlocked
        !system.messagesChannelOn -> BubbleLink.ChannelOff
        system.bubblesAllowed == false -> BubbleLink.SystemBubblesOff
        system.bubblesSelectedOnly -> BubbleLink.SystemBubblesSelectedOnly
        else -> BubbleLink.Ready
    }
}
