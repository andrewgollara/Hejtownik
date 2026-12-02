package pl.hejtownik.android.gift

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.ChristmasGiftApplicationType
import pl.hejtownik.core.model.ChristmasGiftStatus
import pl.hejtownik.core.model.GiftCarrier
import pl.hejtownik.core.model.GiftCountry
import pl.hejtownik.core.model.GiftGender
import pl.hejtownik.core.model.validateTrackingNumber
import pl.hejtownik.core.repo.ChristmasGiftRepository

enum class GiftPhase {
    Loading, Closed, Failed, Form, Applied, Delivered,

    SentUnknown,
}

enum class GiftConfirm { Apply, Withdraw, Shipment }

enum class GiftMessage { Applied, Withdrawn, ShipmentSaved, ClosedOrNotAllowed, NothingFound, Rejected, Network, Incomplete, BadTracking }

@Immutable
data class GiftForm(
    val country: GiftCountry = GiftCountry.Poland,
    val gender: GiftGender? = null,
    val content: String = "",
    val phone: String = "",
    val pickupPoint: String = "",
    val anonymous: Boolean = false,
    val regulationsConsent: Boolean = false,
    val personalDataConsent: Boolean = false,
    val carrier: GiftCarrier = GiftCarrier.InPost,
    val tracking: String = "",
) {
    override fun toString(): String = "GiftForm(redacted)"
}

@Immutable
data class GiftUiState(
    val phase: GiftPhase = GiftPhase.Loading,
    val form: GiftForm = GiftForm(),
    val confirm: GiftConfirm? = null,
    val busy: Boolean = false,
    val message: GiftMessage? = null,
    val drawn: Boolean = false,
    val hasShipment: Boolean = false,
) {
    override fun toString(): String = "GiftUiState(phase=$phase, busy=$busy)"
}

class ChristmasGiftViewModel(private val repository: ChristmasGiftRepository) : ViewModel() {

    private val _state = MutableStateFlow(GiftUiState())
    val state: StateFlow<GiftUiState> = _state.asStateFlow()

    init {
        load()
    }

    fun load() = load(afterApply = false)

    private fun load(afterApply: Boolean) {
        if (_state.value.busy) return
        _state.update { it.copy(busy = true, phase = if (it.phase == GiftPhase.Failed) GiftPhase.Loading else it.phase) }
        viewModelScope.launch { applyStatus(repository.get(), afterApply) }
    }

    private fun applyStatus(result: ApiResult<ChristmasGiftStatus>, afterApply: Boolean) {

        if (afterApply && (result as? ApiResult.Ok)?.value?.application == null) {
            _state.update { GiftUiState(phase = GiftPhase.SentUnknown, message = GiftMessage.Applied) }
            return
        }
        when (result) {
            is ApiResult.Ok -> {
                val status = result.value
                val application = status.application
                _state.update {
                    when {
                        application != null -> it.copy(
                            busy = false,
                            phase = if (application.delivered == true) GiftPhase.Delivered else GiftPhase.Applied,
                            drawn = application.drawn == true,
                            hasShipment = application.hasShipment,
                            form = GiftForm(),
                        )
                        status.worthOffering -> it.copy(busy = false, phase = GiftPhase.Form)
                        else -> GiftUiState(phase = GiftPhase.Closed)
                    }
                }
            }
            is ApiResult.Err -> _state.update {
                when (result.error) {
                    ApiError.Forbidden, ApiError.NotFound -> GiftUiState(phase = GiftPhase.Closed)
                    else -> it.copy(busy = false, phase = GiftPhase.Failed, message = null)
                }
            }
        }
    }

    fun edit(transform: (GiftForm) -> GiftForm) = _state.update { if (it.busy) it else it.copy(form = transform(it.form), message = null) }

    fun ask(step: GiftConfirm) {
        val s = _state.value
        if (s.busy || s.confirm != null) return
        val problem = when (step) {
            GiftConfirm.Apply -> if (toApplication(s.form).problem() != null) GiftMessage.Incomplete else null
            GiftConfirm.Shipment -> if (validateTrackingNumber(s.form.carrier, s.form.tracking).number == null) GiftMessage.BadTracking else null
            GiftConfirm.Withdraw -> null
        }
        _state.update { if (problem != null) it.copy(message = problem) else it.copy(confirm = step, message = null) }
    }

    fun dismissConfirm() = _state.update { it.copy(confirm = null) }

    fun confirm() {
        val s = _state.value
        val step = s.confirm ?: return
        if (s.busy) return
        _state.update { it.copy(confirm = null, busy = true) }
        viewModelScope.launch {
            val form = s.form
            val result = when (step) {
                GiftConfirm.Apply -> repository.apply(toApplication(form))
                GiftConfirm.Withdraw -> repository.withdraw()
                GiftConfirm.Shipment -> repository.registerShipment(form.carrier, form.tracking)
            }
            when (result) {
                is ApiResult.Ok -> {
                    val ok = when (step) {
                        GiftConfirm.Apply -> GiftMessage.Applied
                        GiftConfirm.Withdraw -> GiftMessage.Withdrawn
                        GiftConfirm.Shipment -> GiftMessage.ShipmentSaved
                    }

                    _state.update { it.copy(form = GiftForm(), busy = false, message = ok) }
                    load(afterApply = step == GiftConfirm.Apply)
                }
                is ApiResult.Err -> _state.update { it.copy(busy = false, message = messageFor(result.error)) }
            }
        }
    }

    private fun messageFor(error: ApiError): GiftMessage = when (error) {
        ApiError.Forbidden -> GiftMessage.ClosedOrNotAllowed
        ApiError.NotFound -> GiftMessage.NothingFound
        is ApiError.Validation -> GiftMessage.Rejected
        else -> GiftMessage.Network
    }

    private fun toApplication(f: GiftForm) = ChristmasGiftApplicationType(
        country = f.country, content = f.content, gender = f.gender, phone = f.phone, pickupPoint = f.pickupPoint,
        anonymous = f.anonymous, regulationsConsent = f.regulationsConsent, processingPersonalDataConsent = f.personalDataConsent,
    )

    override fun onCleared() {
        _state.value = GiftUiState()
    }
}

class ChristmasGiftAvailability(private val repository: ChristmasGiftRepository) {
    private val _offered = MutableStateFlow(false)
    val offered: StateFlow<Boolean> = _offered.asStateFlow()
    private var probedFor: String? = null

    suspend fun probe(viewer: String?) {
        if (viewer == null) {
            probedFor = null
            _offered.value = false
            return
        }
        if (viewer.equals(probedFor, ignoreCase = true)) return
        probedFor = viewer
        _offered.value = false
        val result = repository.get()
        _offered.value = viewer.equals(probedFor, ignoreCase = true) && (result as? ApiResult.Ok)?.value?.worthOffering == true
    }
}
