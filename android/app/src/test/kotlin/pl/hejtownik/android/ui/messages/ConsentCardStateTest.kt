package pl.hejtownik.android.ui.messages

import pl.hejtownik.core.model.MessagingAccess
import kotlin.test.Test
import kotlin.test.assertEquals

class ConsentCardStateTest {

    private fun input(
        loggedIn: Boolean = true,
        access: MessagingAccess = MessagingAccess.Verified,
        consent: Boolean = false,
        dismissed: Boolean = false,
        permissionRequired: Boolean = true,
        permissionGranted: Boolean = false,
        requesting: Boolean = false,
    ) = ConsentInputs(loggedIn, access, consent, dismissed, permissionRequired, permissionGranted, requesting)

    @Test
    fun theFirstEntryOffersTheCardOnEveryApiLevel() {
        assertEquals(ConsentCard.Offer, consentCard(input(permissionRequired = true)), "Android 13+: a permission is coming")
        assertEquals(ConsentCard.Offer, consentCard(input(permissionRequired = false, permissionGranted = true)), "below 13: the card is still how consent is given")
    }

    @Test
    fun theCardIsOfferedWhileTheVerdictIsStillUnknownToo() {
        assertEquals(ConsentCard.Offer, consentCard(input(access = MessagingAccess.Unknown)))
    }

    @Test
    fun aGuestAndAnAccountWithoutAccessSeeNoCard() {
        assertEquals(ConsentCard.Hidden, consentCard(input(loggedIn = false)))
        assertEquals(ConsentCard.Hidden, consentCard(input(access = MessagingAccess.NoAccess(null))), "no promise of notifications that cannot come")
    }

    @Test
    fun notNowHidesTheCardAndItStaysHidden() {
        assertEquals(ConsentCard.Hidden, consentCard(input(dismissed = true)))
    }

    @Test
    fun pressingEnableRecordsConsentAndAsksForThePermissionOnlyWhereItIsNeededAndMissing() {
        assertEquals(EnableAction(recordConsent = true, requestPermission = true), onEnablePressed(input(permissionRequired = true, permissionGranted = false)))
        assertEquals(EnableAction(recordConsent = true, requestPermission = false), onEnablePressed(input(permissionRequired = true, permissionGranted = true)))
        assertEquals(EnableAction(recordConsent = true, requestPermission = false), onEnablePressed(input(permissionRequired = false, permissionGranted = true)), "below Android 13 'Włącz' only records the consent")
    }

    @Test
    fun consentWithTheGrantedPermissionOrNoPermissionNeededHidesTheCard() {
        assertEquals(ConsentCard.Hidden, consentCard(input(consent = true, permissionRequired = true, permissionGranted = true)))
        assertEquals(ConsentCard.Hidden, consentCard(input(consent = true, permissionRequired = false, permissionGranted = true)))
    }

    @Test
    fun aRefusedPermissionBecomesALinkToTheSystemSettingsNotACardThatAsksAgain() {
        assertEquals(ConsentCard.PermissionDenied, consentCard(input(consent = true, permissionRequired = true, permissionGranted = false)))
    }

    @Test
    fun whileTheSystemDialogIsUpTheCardDoesNotFlashTheRefusal() {
        assertEquals(ConsentCard.Hidden, consentCard(input(consent = true, permissionRequired = true, permissionGranted = false, requesting = true)))
    }

    @Test
    fun aPermissionTakenBackInTheSystemSettingsShowsTheLinkAgainEvenAfterNotNow() {
        assertEquals(ConsentCard.PermissionDenied, consentCard(input(consent = true, dismissed = true, permissionRequired = true, permissionGranted = false)))
    }
}
