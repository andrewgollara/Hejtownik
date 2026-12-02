package pl.hejtownik.android.messages

import pl.hejtownik.android.messages.notify.BubblePolicy

enum class BubbleOfferTrigger { OpenedFromNotification, Settings }

enum class BubbleOfferState(val requiresDisclosure: Boolean, val showsSystemSettingsLink: Boolean) {

    Hidden(requiresDisclosure = false, showsSystemSettingsLink = false),

    Asking(requiresDisclosure = true, showsSystemSettingsLink = false),

    Enabled(requiresDisclosure = false, showsSystemSettingsLink = false),

    EnabledButSystemOff(requiresDisclosure = false, showsSystemSettingsLink = true),

    Declined(requiresDisclosure = false, showsSystemSettingsLink = false),
}

class BubbleOfferAnswer(val enable: Boolean, val markOffered: Boolean, val state: BubbleOfferState)

object BubbleOffer {

    fun shouldOffer(sdk: Int, enabled: Boolean, offered: Boolean, trigger: BubbleOfferTrigger): Boolean {
        if (!BubblePolicy.available(sdk) || enabled) return false
        return trigger == BubbleOfferTrigger.Settings || !offered
    }

    fun answer(yes: Boolean, systemAllowsBubbles: Boolean?): BubbleOfferAnswer =
        if (yes) BubbleOfferAnswer(enable = true, markOffered = true, state = stateFor(enabled = true, systemAllowsBubbles = systemAllowsBubbles))
        else BubbleOfferAnswer(enable = false, markOffered = true, state = BubbleOfferState.Declined)

    fun stateFor(enabled: Boolean, systemAllowsBubbles: Boolean?): BubbleOfferState = when {
        !enabled -> BubbleOfferState.Hidden
        systemAllowsBubbles == false -> BubbleOfferState.EnabledButSystemOff
        else -> BubbleOfferState.Enabled
    }
}
