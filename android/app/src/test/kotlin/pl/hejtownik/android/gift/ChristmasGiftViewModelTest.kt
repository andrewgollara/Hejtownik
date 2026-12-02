package pl.hejtownik.android.gift

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.json.Json
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.model.ChristmasGiftApplicationType
import pl.hejtownik.core.model.ChristmasGiftStatus
import pl.hejtownik.core.model.GiftCarrier
import pl.hejtownik.core.repo.ChristmasGiftRepository
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChristmasGiftViewModelTest {

    private class Fake(var status: ApiResult<ChristmasGiftStatus>) : ChristmasGiftRepository {
        var applies = 0
        var withdraws = 0
        var shipments = 0
        var gate: CompletableDeferred<Unit>? = null
        var writeResult: ApiResult<Unit> = ApiResult.Ok(Unit)
        override suspend fun get() = status
        override suspend fun apply(application: ChristmasGiftApplicationType): ApiResult<Unit> { applies++; gate?.await(); return writeResult }
        override suspend fun withdraw(): ApiResult<Unit> { withdraws++; return writeResult }
        override suspend fun registerShipment(carrier: GiftCarrier, trackingNumber: String): ApiResult<Unit> { shipments++; return writeResult }
    }

    private fun status(json: String) = ApiResult.Ok(ChristmasGiftStatus.from(Json.parseToJsonElement(json)))
    private val open = """{"open":true,"may_apply":true}"""
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)
    @AfterTest fun tearDown() = Dispatchers.resetMain()

    private fun ChristmasGiftViewModel.fill(consents: Boolean = true) = edit {
        it.copy(content = "tekst", phone = "600", pickupPoint = "WAW01", regulationsConsent = consents, personalDataConsent = consents)
    }

    @Test
    fun anOpenEditionShowsTheFormWithEveryConsentUnchecked() = runTest {
        val vm = ChristmasGiftViewModel(Fake(status(open)))
        advanceUntilIdle()
        assertEquals(GiftPhase.Form, vm.state.value.phase)
        assertFalse(vm.state.value.form.regulationsConsent)
        assertFalse(vm.state.value.form.personalDataConsent)
    }

    @Test
    fun nothingIsSentWithoutTheConfirmationAndNothingWithoutBothConsents() = runTest {
        val repo = Fake(status(open))
        val vm = ChristmasGiftViewModel(repo)
        advanceUntilIdle()
        vm.fill(consents = false)
        vm.ask(GiftConfirm.Apply)
        assertEquals(GiftMessage.Incomplete, vm.state.value.message)
        assertNull(vm.state.value.confirm)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(0, repo.applies)
        vm.fill()
        vm.ask(GiftConfirm.Apply)
        assertEquals(GiftConfirm.Apply, vm.state.value.confirm)
        assertEquals(0, repo.applies, "asking is not sending")
        vm.dismissConfirm()
        vm.confirm()
        advanceUntilIdle()
        assertEquals(0, repo.applies, "a dismissed confirmation sends nothing")
    }

    @Test
    fun aDoubleConfirmSendsOnce() = runTest {
        val repo = Fake(status(open)).also { it.gate = CompletableDeferred() }
        val vm = ChristmasGiftViewModel(repo)
        advanceUntilIdle()
        vm.fill()
        vm.ask(GiftConfirm.Apply)
        vm.confirm()
        vm.confirm()
        vm.ask(GiftConfirm.Apply)
        advanceUntilIdle()
        assertEquals(1, repo.applies)
        assertTrue(vm.state.value.busy)
        repo.gate!!.complete(Unit)
        repo.status = status("""{"open":true,"application":{"country":"pl"}}""")
        advanceUntilIdle()
        assertEquals(GiftPhase.Applied, vm.state.value.phase)
        assertEquals(1, repo.applies)
        assertEquals("", vm.state.value.form.phone, "the personal data is wiped after the send")
    }

    @Test
    fun afterASuccessfulApplyAReloadWithoutAnApplicationIsSentStatusUnknownNotClosed() = runTest {
        val repo = Fake(status(open))
        val vm = ChristmasGiftViewModel(repo)
        advanceUntilIdle()
        vm.fill()
        vm.ask(GiftConfirm.Apply)
        for (reload in listOf(status("""{"open":false}"""), status("{}"), ApiResult.Err(ApiError.Forbidden), ApiResult.Err(ApiError.NotFound))) {
            repo.status = reload
            vm.confirm()
            advanceUntilIdle()
            assertEquals(GiftPhase.SentUnknown, vm.state.value.phase, "$reload")
            assertEquals(GiftMessage.Applied, vm.state.value.message)
            assertEquals("", vm.state.value.form.phone)

            repo.status = status(open)
            vm.load()
            advanceUntilIdle()
            vm.fill()
            vm.ask(GiftConfirm.Apply)
        }
        assertEquals(4, repo.applies)
    }

    @Test
    fun aClosedEditionDropsTheForm() = runTest {
        val repo = Fake(status(open))
        val vm = ChristmasGiftViewModel(repo)
        advanceUntilIdle()
        vm.fill()
        vm.ask(GiftConfirm.Apply)
        repo.writeResult = ApiResult.Err(ApiError.Forbidden)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(GiftMessage.ClosedOrNotAllowed, vm.state.value.message)
        repo.status = ApiResult.Err(ApiError.Forbidden)
        vm.load()
        advanceUntilIdle()
        assertEquals(GiftPhase.Closed, vm.state.value.phase)
        assertEquals("", vm.state.value.form.phone, "no stale form")
    }

    @Test
    fun withdrawNeedsAConfirmation() = runTest {
        val repo = Fake(status("""{"application":{"country":"pl"}}"""))
        val vm = ChristmasGiftViewModel(repo)
        advanceUntilIdle()
        assertEquals(GiftPhase.Applied, vm.state.value.phase)
        vm.ask(GiftConfirm.Withdraw)
        assertEquals(0, repo.withdraws)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(1, repo.withdraws)
    }

    @Test
    fun theParcelIsValidatedThenConfirmed() = runTest {
        val repo = Fake(status("""{"application":{"drawn":true}}"""))
        val vm = ChristmasGiftViewModel(repo)
        advanceUntilIdle()
        vm.edit { it.copy(tracking = "123") }
        vm.ask(GiftConfirm.Shipment)
        assertEquals(GiftMessage.BadTracking, vm.state.value.message)
        vm.edit { it.copy(tracking = "123456789012345678901234") }
        vm.ask(GiftConfirm.Shipment)
        vm.confirm()
        advanceUntilIdle()
        assertEquals(1, repo.shipments)
    }

    @Test
    fun deliveredIsItsOwnState() = runTest {
        val vm = ChristmasGiftViewModel(Fake(status("""{"application":{"delivered":true}}""")))
        advanceUntilIdle()
        assertEquals(GiftPhase.Delivered, vm.state.value.phase)
    }

    @Test
    fun theDrawerEntryAppearsOnlyWhenOpenAndNeverForAGuestOrAnError() = runTest {
        val repo = Fake(status(open))
        val availability = ChristmasGiftAvailability(repo)
        availability.probe(null)
        assertFalse(availability.offered.value)
        availability.probe("kasia")
        assertTrue(availability.offered.value)
        availability.probe(null)
        assertFalse(availability.offered.value)
        repo.status = ApiResult.Err(ApiError.Forbidden)
        availability.probe("kasia")
        assertFalse(availability.offered.value)
        repo.status = status("""{"open":false}""")
        availability.probe("ola")
        assertFalse(availability.offered.value)
    }

    @Test
    fun theStateNeverPrintsThePersonalData() = runTest {
        val vm = ChristmasGiftViewModel(Fake(status(open)))
        advanceUntilIdle()
        vm.fill()
        assertFalse("600" in vm.state.value.toString() || "WAW01" in vm.state.value.form.toString())
    }
}
