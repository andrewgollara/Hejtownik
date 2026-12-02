package pl.hejtownik.android.ui.messages

import pl.hejtownik.core.model.MessagingAccess

sealed interface ConsentCard {

    data object Hidden : ConsentCard

    data object Offer : ConsentCard

    data object PermissionDenied : ConsentCard
}

data class ConsentInputs(
    val loggedIn: Boolean,
    val access: MessagingAccess,
    val consent: Boolean,
    val dismissed: Boolean,
    val permissionRequired: Boolean,
    val permissionGranted: Boolean,
    val requesting: Boolean = false,
)

fun consentCard(input: ConsentInputs): ConsentCard = when {
    !input.loggedIn -> ConsentCard.Hidden

    input.access is MessagingAccess.NoAccess -> ConsentCard.Hidden
    input.consent && (!input.permissionRequired || input.permissionGranted) -> ConsentCard.Hidden
    input.consent -> if (input.requesting) ConsentCard.Hidden else ConsentCard.PermissionDenied
    input.dismissed -> ConsentCard.Hidden
    else -> ConsentCard.Offer
}

data class EnableAction(val recordConsent: Boolean, val requestPermission: Boolean)

fun onEnablePressed(input: ConsentInputs): EnableAction = EnableAction(recordConsent = true, requestPermission = input.permissionRequired && !input.permissionGranted)
