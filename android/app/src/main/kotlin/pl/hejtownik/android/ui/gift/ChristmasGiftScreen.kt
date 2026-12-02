package pl.hejtownik.android.ui.gift

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.gift.ChristmasGiftViewModel
import pl.hejtownik.android.gift.GiftConfirm
import pl.hejtownik.android.gift.GiftMessage
import pl.hejtownik.android.gift.GiftPhase
import pl.hejtownik.android.gift.GiftUiState
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.android.ui.common.LoadingPanel
import pl.hejtownik.core.model.GiftCarrier
import pl.hejtownik.core.model.GiftCountry
import pl.hejtownik.core.model.GiftGender
import pl.hejtownik.designsystem.component.HejtoDetailTopBar

private val PersonalData = KeyboardOptions(autoCorrectEnabled = false)

@Composable
fun ChristmasGiftScreen(
    onBack: () -> Unit,
    onOpenMessages: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChristmasGiftViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.gift_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.message?.let {
                Text(stringResource(it.res()), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.primary)
            }
            when (state.phase) {
                GiftPhase.Loading -> LoadingPanel(stringResource(R.string.gift_loading))
                GiftPhase.SentUnknown -> Notice(R.string.gift_sent_title, R.string.gift_sent_body)
                GiftPhase.Closed -> Notice(R.string.gift_closed_title, R.string.gift_closed_body)
                GiftPhase.Failed -> {
                    Text(stringResource(R.string.gift_failed_title), style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = viewModel::load) { Text(stringResource(R.string.gift_retry)) }
                }
                GiftPhase.Form -> ApplyForm(state, viewModel)
                GiftPhase.Applied -> Applied(state, viewModel, onOpenMessages)
                GiftPhase.Delivered -> {
                    Notice(R.string.gift_delivered_title, R.string.gift_applied_body)
                    OutlinedButton(onClick = onOpenMessages) { Text(stringResource(R.string.gift_open_messages)) }
                }
            }
        }
    }
    state.confirm?.let { step ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfirm,
            title = { Text(stringResource(step.title())) },
            text = { Text(stringResource(step.body())) },
            confirmButton = { TextButton(onClick = viewModel::confirm, enabled = !state.busy) { Text(stringResource(R.string.gift_confirm_yes)) } },
            dismissButton = { TextButton(onClick = viewModel::dismissConfirm) { Text(stringResource(R.string.gift_confirm_no)) } },
        )
    }
}

@Composable
private fun Notice(@StringRes title: Int, @StringRes body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(body))
}

@Composable
private fun ApplyForm(state: GiftUiState, vm: ChristmasGiftViewModel) {
    val f = state.form
    Text(stringResource(R.string.gift_intro))
    Choice(R.string.gift_country_pl, f.country == GiftCountry.Poland) { vm.edit { it.copy(country = GiftCountry.Poland) } }
    Choice(R.string.gift_country_other, f.country == GiftCountry.Other) { vm.edit { it.copy(country = GiftCountry.Other) } }
    Choice(R.string.gift_gender_none, f.gender == null) { vm.edit { it.copy(gender = null) } }
    Choice(R.string.gift_gender_male, f.gender == GiftGender.Male) { vm.edit { it.copy(gender = GiftGender.Male) } }
    Choice(R.string.gift_gender_female, f.gender == GiftGender.Female) { vm.edit { it.copy(gender = GiftGender.Female) } }
    OutlinedTextField(
        f.content, { v -> vm.edit { it.copy(content = v) } }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.gift_content_label)) }, minLines = 3, keyboardOptions = PersonalData,
    )
    OutlinedTextField(
        f.phone, { v -> vm.edit { it.copy(phone = v) } }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.gift_phone_label)) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, autoCorrectEnabled = false),
    )
    OutlinedTextField(f.pickupPoint, { v -> vm.edit { it.copy(pickupPoint = v) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.gift_pickup_label)) }, singleLine = true, keyboardOptions = PersonalData)
    Check(R.string.gift_anonymous, f.anonymous) { c -> vm.edit { it.copy(anonymous = c) } }
    Check(R.string.gift_consent_regulations, f.regulationsConsent) { c -> vm.edit { it.copy(regulationsConsent = c) } }
    Check(R.string.gift_consent_data, f.personalDataConsent) { c -> vm.edit { it.copy(personalDataConsent = c) } }
    Text(stringResource(R.string.gift_privacy_note), style = MaterialTheme.typography.bodySmall)
    Button(onClick = { vm.ask(GiftConfirm.Apply) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.gift_apply)) }
}

@Composable
private fun Applied(state: GiftUiState, vm: ChristmasGiftViewModel, onOpenMessages: () -> Unit) {
    val f = state.form
    Notice(R.string.gift_applied_title, R.string.gift_applied_body)
    OutlinedButton(onClick = onOpenMessages) { Text(stringResource(R.string.gift_open_messages)) }
    if (state.drawn) {
        Text(stringResource(R.string.gift_drawn_note))
    } else {
        OutlinedButton(onClick = { vm.ask(GiftConfirm.Withdraw) }, enabled = !state.busy) { Text(stringResource(R.string.gift_withdraw)) }
    }
    Text(stringResource(R.string.gift_shipment_title), style = MaterialTheme.typography.titleMedium)
    Choice(R.string.gift_carrier_inpost, f.carrier == GiftCarrier.InPost) { vm.edit { it.copy(carrier = GiftCarrier.InPost) } }
    Choice(R.string.gift_carrier_other, f.carrier == GiftCarrier.Other) { vm.edit { it.copy(carrier = GiftCarrier.Other) } }
    OutlinedTextField(f.tracking, { v -> vm.edit { it.copy(tracking = v) } }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.gift_tracking_label)) }, singleLine = true, keyboardOptions = PersonalData)
    Text(stringResource(R.string.gift_shipment_note), style = MaterialTheme.typography.bodySmall)
    Button(onClick = { vm.ask(GiftConfirm.Shipment) }, enabled = !state.busy) { Text(stringResource(R.string.gift_shipment_save)) }
}

@Composable
private fun Choice(@StringRes label: Int, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(selected, onValueChange = { onSelect() }, role = Role.RadioButton), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = null)
        Text(stringResource(label), Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun Check(@StringRes label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, onValueChange = onChange, role = Role.Checkbox), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(stringResource(label), Modifier.padding(start = 12.dp))
    }
}

private fun GiftMessage.res(): Int = when (this) {
    GiftMessage.Applied -> R.string.gift_msg_applied
    GiftMessage.Withdrawn -> R.string.gift_msg_withdrawn
    GiftMessage.ShipmentSaved -> R.string.gift_msg_shipment_saved
    GiftMessage.ClosedOrNotAllowed -> R.string.gift_msg_closed
    GiftMessage.NothingFound -> R.string.gift_msg_not_found
    GiftMessage.Rejected -> R.string.gift_msg_rejected
    GiftMessage.Network -> R.string.gift_msg_network
    GiftMessage.Incomplete -> R.string.gift_msg_incomplete
    GiftMessage.BadTracking -> R.string.gift_msg_bad_tracking
}

private fun GiftConfirm.title(): Int = when (this) {
    GiftConfirm.Apply -> R.string.gift_confirm_apply_title
    GiftConfirm.Withdraw -> R.string.gift_confirm_withdraw_title
    GiftConfirm.Shipment -> R.string.gift_confirm_shipment_title
}

private fun GiftConfirm.body(): Int = when (this) {
    GiftConfirm.Apply -> R.string.gift_confirm_apply_body
    GiftConfirm.Withdraw -> R.string.gift_confirm_withdraw_body
    GiftConfirm.Shipment -> R.string.gift_confirm_shipment_body
}
