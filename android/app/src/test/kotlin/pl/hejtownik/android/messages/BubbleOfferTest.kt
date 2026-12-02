package pl.hejtownik.android.messages

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BubbleOfferTest {

    @Test
    fun theOfferAppearsOnceAfterTheFirstConversationOpenedFromANotification() {
        assertTrue(BubbleOffer.shouldOffer(sdk = 34, enabled = false, offered = false, trigger = BubbleOfferTrigger.OpenedFromNotification))
        assertFalse(BubbleOffer.shouldOffer(34, false, true, BubbleOfferTrigger.OpenedFromNotification), "remembered either way: asked once per account")
        assertFalse(BubbleOffer.shouldOffer(34, true, false, BubbleOfferTrigger.OpenedFromNotification), "already on")
    }

    @Test
    fun noOfferWhereThePlatformHasNoBubbles() {
        for (trigger in BubbleOfferTrigger.entries) {
            assertFalse(BubbleOffer.shouldOffer(29, false, false, trigger), "API 29 $trigger")
            assertFalse(BubbleOffer.shouldOffer(28, false, false, trigger), "API 28 $trigger")
        }
    }

    @Test
    fun theSettingsCanAskAgainEvenAfterTheOfferWasAnsweredButNotWhileOn() {
        assertTrue(BubbleOffer.shouldOffer(34, enabled = false, offered = true, trigger = BubbleOfferTrigger.Settings))
        assertFalse(BubbleOffer.shouldOffer(34, enabled = true, offered = true, trigger = BubbleOfferTrigger.Settings))
    }

    @Test
    fun yesTurnsBubblesOnAndRemembersThatTheOfferWasMade() {
        val answer = BubbleOffer.answer(yes = true, systemAllowsBubbles = true)
        assertTrue(answer.enable)
        assertTrue(answer.markOffered)
        assertEquals(BubbleOfferState.Enabled, answer.state)
    }

    @Test
    fun noKeepsThemOffAndRemembersTheAnswer() {
        val answer = BubbleOffer.answer(yes = false, systemAllowsBubbles = true)
        assertFalse(answer.enable)
        assertTrue(answer.markOffered)
        assertEquals(BubbleOfferState.Declined, answer.state)
    }

    @Test
    fun yesWhileTheSystemRefusesBubblesSaysSoAndOffersTheSystemSettings() {
        val answer = BubbleOffer.answer(yes = true, systemAllowsBubbles = false)
        assertTrue(answer.enable, "the app's switch is the offer; the system has the last word")
        assertEquals(BubbleOfferState.EnabledButSystemOff, answer.state)
        assertTrue(answer.state.showsSystemSettingsLink)
    }

    @Test
    fun anUnknownSystemAnswerIsNotTreatedAsARefusal() {
        assertEquals(BubbleOfferState.Enabled, BubbleOffer.answer(yes = true, systemAllowsBubbles = null).state)
    }

    @Test
    fun theStateOfAnAlreadyEnabledSettingFollowsTheSystem() {
        assertEquals(BubbleOfferState.Hidden, BubbleOffer.stateFor(enabled = false, systemAllowsBubbles = true))
        assertEquals(BubbleOfferState.Enabled, BubbleOffer.stateFor(enabled = true, systemAllowsBubbles = true))
        assertEquals(BubbleOfferState.EnabledButSystemOff, BubbleOffer.stateFor(enabled = true, systemAllowsBubbles = false))
    }

    @Test
    fun theOfferIsRememberedPerAccountAndForgottenWithTheAccount() {
        val kasia = MessagingState(account = "kasia").withBubbleOffered()
        assertTrue(kasia.bubbleOffered)
        assertFalse(kasia.forAccount("ola").bubbleOffered, "another account is offered again")
        assertTrue(kasia.forAccount("KASIA").bubbleOffered)
        assertFalse(MessagingState().bubbleOffered)
    }

    @Test
    fun theOfferTextSaysTheAvatarShowsOverEveryAppAndInScreenSharing() {

        assertEquals(BubbleOfferState.Asking.requiresDisclosure, true)
        assertEquals(BubbleOfferState.Hidden.requiresDisclosure, false)
    }
}
