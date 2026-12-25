package pl.hejtownik.android.stats

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.stats.ChallengeCatalogue
import java.time.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class StatsChallengesViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val december = LocalDate.of(2026, 12, 25)

    @BeforeTest fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test
    fun itShowsEveryChallengeOfTheCatalogueInItsOrder() = runTest(dispatcher) {
        val vm = StatsChallengesViewModel(MutableStateFlow(true), loggedInSession(dispatcher), MyMonthFigures()) { december }
        advanceUntilIdle()
        assertEquals(ChallengeCatalogue.challenges.map { it.tag }, vm.state.value.cards.map { it.challenge.tag })
        assertEquals(13, vm.state.value.cards.size)
        assertTrue(vm.state.value.paired)
        assertEquals("kasia", vm.state.value.account)
    }

    @Test
    fun aFigureIsOnTheCardOnlyWhenARankingHasShownItForThisMonth() = runTest(dispatcher) {
        val figures = MyMonthFigures()
        figures.remember("rowerowyrownik", "2026-12", cell("900 km"))
        figures.remember("sztafeta", "2026-11", cell("12 km"))
        val vm = StatsChallengesViewModel(MutableStateFlow(true), loggedInSession(dispatcher), figures) { december }
        advanceUntilIdle()
        val cards = vm.state.value.cards.associateBy { it.challenge.tag }
        assertEquals("900 km", cards.getValue("rowerowyrownik").myMonth?.text)
        assertEquals("2026-12", cards.getValue("rowerowyrownik").monthLabel)
        assertNull(cards.getValue("sztafeta").myMonth, "last month's figure is not this month's")
        assertNull(cards.getValue("oceankrwi").myMonth)
    }

    @Test
    fun aFigureThatArrivesLaterAppears() = runTest(dispatcher) {
        val figures = MyMonthFigures()
        val vm = StatsChallengesViewModel(MutableStateFlow(true), loggedInSession(dispatcher), figures) { december }
        advanceUntilIdle()
        assertTrue(vm.state.value.cards.all { it.myMonth == null })
        figures.remember("sztafeta", "2026-12", cell("12 km"))
        advanceUntilIdle()
        assertEquals("12 km", vm.state.value.cards.first { it.challenge.tag == "sztafeta" }.myMonth?.text)
    }

    @Test
    fun whenNotPairedTheScreenSaysSoAndShowsNoFigures() = runTest(dispatcher) {
        val figures = MyMonthFigures().also { it.remember("rowerowyrownik", "2026-12", cell("900 km")) }
        val paired = MutableStateFlow(false)
        val vm = StatsChallengesViewModel(paired, loggedInSession(dispatcher), figures) { december }
        advanceUntilIdle()
        assertFalse(vm.state.value.paired)
        assertTrue(vm.state.value.cards.all { it.myMonth == null })
        paired.value = true
        advanceUntilIdle()
        assertTrue(vm.state.value.paired)
    }

    @Test
    fun aGuestHasNoAccountNameAndSoNoOwnStatsLink() = runTest(dispatcher) {
        val vm = StatsChallengesViewModel(MutableStateFlow(true), guestSession(dispatcher), MyMonthFigures()) { december }
        advanceUntilIdle()
        assertNull(vm.state.value.account)
    }
}
