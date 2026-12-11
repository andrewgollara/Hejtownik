package pl.hejtownik.android.tinder

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.feed.FeedError
import pl.hejtownik.android.messages.FakeConversationRepository
import pl.hejtownik.android.messages.MessagingAccessStore
import pl.hejtownik.android.messages.TestClock
import pl.hejtownik.android.messages.TestMessageStrings
import pl.hejtownik.android.messages.conversation
import pl.hejtownik.android.messages.message
import pl.hejtownik.android.messages.person
import pl.hejtownik.android.settings.InMemoryLocalSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.useractions.BlockedUsersStore
import pl.hejtownik.core.api.ApiError
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.model.Conversation
import pl.hejtownik.core.model.ConversationParticipant
import pl.hejtownik.core.model.ConversationStatus
import pl.hejtownik.core.model.MessagingAccess
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class TinderViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val clock = TestClock()
    private val repo = FakeConversationRepository(clock)
    private val access = MessagingAccessStore(clock).apply {
        bind("kasia")
        set("kasia", MessagingAccess.Verified)
    }
    private val blocked = BlockedUsersStore()
    private val viewer = ViewerStore().apply { set("kasia") }
    private val store = MemoryTinderStore()

    private val settings = InMemoryLocalSettings(LocalSettings(hejtoTinder = true))

    private fun viewModel(session: SessionManager) = TinderViewModel(
        conversations = repo,
        sessionManager = session,
        viewer = viewer,
        accessStore = access,
        blocked = blocked,
        store = store,
        strings = TestMessageStrings,
        clock = clock,
        zone = { ZoneId.of("Europe/Warsaw") },
        settings = settings,
    )

    private val TinderViewModel.current get() = state.value
    private fun TinderViewModel.names() = current.deck.map { it.username }

    private fun fill(vararg names: String) {
        repo.active.clear()
        names.forEachIndexed { i, name -> repo.active += conversation("c$i-$name", with = name) }
    }

    private fun withRank(base: Conversation, rank: String): Conversation =
        base.copy(participants = base.participants.map { p -> if (p.user?.username == "kasia") p else ConversationParticipant(p.user?.copy(rank = rank)) })

    @Test
    fun aGuestGetsNothingAndNothingIsAsked() = runTest(dispatcher) {
        val vm = viewModel(guestSession(dispatcher))
        advanceUntilIdle()
        assertEquals(TinderLoad.NotSignedIn, vm.current.load)
        assertEquals(emptyList(), repo.calls)
    }

    @Test
    fun withoutAKnownAccessTheDeckSendsPeopleToTheMessagesAndAsksNothing() = runTest(dispatcher) {
        access.bind(null)
        access.bind("kasia")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(TinderLoad.NeedsMessages, vm.current.load)
        assertEquals(emptyList(), repo.calls, "no probe, no list: only what the messages screen already learned is used")
    }

    @Test
    fun comingBackFromTheMessagesLoadsTheDeckOnceTheAccessIsKnown() = runTest(dispatcher) {
        fill("anna_test")
        access.bind(null)
        access.bind("kasia")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.reloadIfWaiting()
        advanceUntilIdle()
        assertEquals(TinderLoad.NeedsMessages, vm.current.load, "still unknown: still nothing asked")
        assertEquals(emptyList(), repo.calls)
        access.set("kasia", MessagingAccess.Verified)
        vm.reloadIfWaiting()
        advanceUntilIdle()
        assertEquals(listOf("anna_test"), vm.names())
        vm.reloadIfWaiting()
        advanceUntilIdle()
        assertEquals(1, repo.calls.size, "a deck that is there is not read again")
    }

    @Test
    fun theDeckIsThePeopleOfTheListAndOnlyTheListIsRead() = runTest(dispatcher) {
        repo.active += withRank(
            conversation("c1", with = "anna_test", last = message("m1", author = "anna_test", content = "Cześć, co słychać?")),
            rank = "Gwiazda",
        )
        repo.active += conversation("c2", with = "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(TinderLoad.Ready, vm.current.load)
        assertEquals(listOf("list:active::0"), repo.calls)
        val first = vm.current.deck.first()
        assertEquals("anna_test", first.name)
        assertEquals("Gwiazda", first.rank)
        assertEquals("Cześć, co słychać?", first.snippet)
        assertEquals(listOf("anna_test", "bartek_test"), vm.names())
    }

    @Test
    fun peopleWhoLeftOrAreBlockedAndConversationsWithNoUserAreNotInTheDeck() = runTest(dispatcher) {
        repo.active += conversation("c1", with = "anna_test")
        repo.active += conversation("c2", with = "left_test", status = ConversationStatus.Left)
        repo.active += conversation("c3", with = "blocked_test", status = ConversationStatus.Blocked)
        repo.active += conversation("c4", with = "hidden_test")
        repo.active += conversation("c5", with = "x").copy(participants = listOf(ConversationParticipant(person("kasia"))))
        blocked.set("hidden_test", true)
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("anna_test"), vm.names())
    }

    @Test
    fun aPersonWhoIsInTwoConversationsIsOneCard() = runTest(dispatcher) {
        repo.active += conversation("c1", with = "anna_test")
        repo.active += conversation("c2", with = "Anna_Test")
        repo.active += conversation("c3", with = "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("anna_test", "bartek_test"), vm.names())
    }

    @Test
    fun morePagesAreReadUntilTheListEnds() = runTest(dispatcher) {
        repeat(120) { repo.active += conversation("c$it", with = "user_$it") }
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(120, vm.current.deck.size)
        assertEquals(listOf("list:active::0", "list:active::50", "list:active::100"), repo.calls)
    }

    @Test
    fun aFailedReadIsAStateWithARetryAndNothingIsInTheDeck() = runTest(dispatcher) {
        fill("anna_test")
        repo.listFailure = ApiError.Network(RuntimeException("offline"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertIs<TinderLoad.Failed>(vm.current.load)
        assertEquals(FeedError.Network, (vm.current.load as TinderLoad.Failed).error)
        repo.listFailure = null
        vm.load()
        advanceUntilIdle()
        assertEquals(TinderLoad.Ready, vm.current.load)
        assertEquals(listOf("anna_test"), vm.names())
    }

    @Test
    fun aMatchOfThreeHundredAndFiftyConversationsStopsAtThreeHundredCardsAndSixReads() = runTest(dispatcher) {
        repeat(350) { repo.active += conversation("c$it", with = "user_$it") }
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(300, vm.current.deck.size)
        assertEquals((0 until 6).map { "list:active::${it * 50}" }, repo.calls)
    }

    @Test
    fun aPersonBlockedWhileTheDeckIsOpenLeavesItAndComesBackWhenUnblocked() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        blocked.set("anna_test", true)
        advanceUntilIdle()
        assertEquals(listOf("bartek_test"), vm.names())
        blocked.set("anna_test", false)
        advanceUntilIdle()
        assertEquals(listOf("anna_test", "bartek_test"), vm.names())
        assertEquals(1, repo.calls.size, "a change of the blocked list asks the server nothing")
    }

    @Test
    fun aRightSwipeIsAMatchAndTheMomentNamesThePerson() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        assertEquals(listOf("bartek_test"), vm.names())
        assertEquals("anna_test", vm.current.justMatched?.name)
        assertEquals(listOf("anna_test"), vm.current.matches.map { it.username })
        assertTrue(vm.current.canUndo)
        vm.dismissMatch()
        assertNull(vm.current.justMatched)
    }

    @Test
    fun aLeftSwipeIsAPassWithNoMoment() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.pass()
        assertEquals(listOf("bartek_test"), vm.names())
        assertNull(vm.current.justMatched)
        assertTrue(vm.current.matches.isEmpty())
        assertEquals(listOf("anna_test"), store.state.value.passes)
    }

    @Test
    fun undoBringsTheLastCardBackToTheFrontAndForgetsTheMatch() = runTest(dispatcher) {
        fill("anna_test", "bartek_test", "celina_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.pass()
        vm.match()
        vm.undo()
        assertEquals(listOf("bartek_test", "celina_test"), vm.names())
        assertTrue(vm.current.matches.isEmpty())
        assertNull(vm.current.justMatched)
        assertTrue(vm.current.canUndo, "the first pass can still be taken back")
        vm.undo()
        assertEquals(listOf("anna_test", "bartek_test", "celina_test"), vm.names())
        assertFalse(vm.current.canUndo)
        vm.undo()
        assertEquals(3, vm.current.deck.size)
    }

    @Test
    fun undoAfterTheRejectedCameBackTakesBackTheLastSwipeThatIsLeft() = runTest(dispatcher) {
        fill("a_test", "b_test", "c_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        vm.pass()
        vm.showRejectedAgain()
        assertEquals(listOf("b_test", "c_test"), vm.names())
        vm.pass()
        vm.pass()
        assertTrue(vm.current.endOfDeck)
        vm.showRejectedAgain()
        assertEquals(listOf("b_test", "c_test"), vm.names())
        vm.undo()
        assertEquals(listOf("a_test", "b_test", "c_test"), vm.names(), "the match is the last swipe that is left, and it comes first")
        assertTrue(vm.current.matches.isEmpty())
    }

    @Test
    fun undoKeepsTheTakenBackCardInFrontOfThoseThatWereNeverSwiped() = runTest(dispatcher) {
        fill("a_test", "b_test", "c_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.pass()
        vm.pass()
        vm.undo()
        assertEquals(listOf("b_test", "c_test"), vm.names())
        vm.match()
        assertEquals(listOf("c_test"), vm.names(), "the front card is used up by the next swipe")
        vm.undo()
        assertEquals(listOf("b_test", "c_test"), vm.names())
    }

    @Test
    fun undoAtTheEndOfTheDeckBringsTheLastCardBack() = runTest(dispatcher) {
        fill("a_test", "b_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        vm.pass()
        assertTrue(vm.current.endOfDeck)
        assertTrue(vm.current.canUndo)
        vm.undo()
        assertFalse(vm.current.endOfDeck)
        assertEquals(listOf("b_test"), vm.names())
        assertNull(vm.current.justMatched)
    }

    @Test
    fun whenTheLastSwipedPersonIsNoLongerOnTheListThereIsNothingToTakeBack() = runTest(dispatcher) {
        fill("a_test", "b_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.pass()
        vm.pass()
        assertTrue(vm.current.canUndo)
        repo.active.removeAll { it.participants.any { p -> p.user?.username == "b_test" } }
        vm.load()
        advanceUntilIdle()
        assertFalse(vm.current.canUndo)
        val before = store.state.value
        vm.undo()
        assertEquals(before, store.state.value, "undo changes nothing")
        assertTrue(vm.current.endOfDeck)
    }

    @Test
    fun turningTheSwitchOffForgetsThePeopleFromMemoryAndTurningItOnReadsThemAgain() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        settings.update { it.copy(hejtoTinder = false) }
        advanceUntilIdle()
        assertEquals(TinderUiState(), vm.current, "no card, no snippet, no match name is left in the state")
        vm.dismissMatch()
        vm.match()
        assertEquals(TinderUiState(), vm.current, "nothing to swipe")
        settings.update { it.copy(hejtoTinder = true) }
        advanceUntilIdle()
        assertEquals(2, repo.calls.size, "the list is read again")
        assertEquals(listOf("bartek_test"), vm.names())
    }

    @Test
    fun swipingWithAnEmptyDeckDoesNothing() = runTest(dispatcher) {
        fill()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        vm.pass()
        assertTrue(store.state.value.swipes.isEmpty())
    }

    @Test
    fun theEndOfTheDeckIsReachedAndTheRejectedCanComeBack() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        vm.pass()
        assertTrue(vm.current.endOfDeck)
        assertTrue(vm.current.hasPasses)
        vm.showRejectedAgain()
        assertEquals(listOf("bartek_test"), vm.names())
        assertEquals(listOf("anna_test"), vm.current.matches.map { it.username }, "a match is not undone by this")
        assertFalse(vm.current.endOfDeck)
    }

    @Test
    fun whoWasSwipedBeforeStaysSwipedAfterARestart() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        viewModel(loggedInSession(dispatcher)).also { advanceUntilIdle() }.pass()
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("bartek_test"), vm.names())
    }

    @Test
    fun anotherAccountNeverSeesTheLastOnesSwipes() = runTest(dispatcher) {
        store.commit { it.forAccount("ola").withSwipe("anna_test", SwipeDecision.Pass).withSwipe("bartek_test", SwipeDecision.Match) }
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("anna_test", "bartek_test"), vm.names())
        assertTrue(vm.current.matches.isEmpty())
        assertEquals("kasia", store.state.value.account)
    }

    @Test
    fun aMatchCanBeForgottenAndEverythingCanBeForgotten() = runTest(dispatcher) {
        fill("anna_test", "bartek_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        vm.match()
        vm.dismissMatch()
        vm.match()
        vm.dismissMatch()
        assertTrue(vm.current.endOfDeck)
        vm.forgetMatch("anna_test")
        assertEquals(listOf("bartek_test"), vm.current.matches.map { it.username })
        assertEquals(listOf("anna_test"), vm.names(), "forgotten means back in the deck")
        vm.forgetEverything()
        assertEquals(TinderState(account = "kasia"), store.state.value)
        assertEquals(listOf("anna_test", "bartek_test"), vm.names())
    }

    @Test
    fun nothingOfTheMessagesIsEverKept() = runTest(dispatcher) {
        repo.active += conversation("c1", with = "anna_test", last = message("m1", author = "anna_test", content = "TAJNY TEKST WIADOMOŚCI"))
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals("TAJNY TEKST WIADOMOŚCI", vm.current.deck.single().snippet)
        vm.match()
        val kept = store.state.value
        assertEquals(listOf(Swipe("anna_test", SwipeDecision.Match)), kept.swipes)
        assertFalse(kept.toString().contains("TAJNY"))
        assertFalse(vm.current.toString().contains("TAJNY") || vm.current.toString().contains("anna_test"), "the state prints no name and no text")
    }

    @Test
    fun theMatchesListKeepsTheNameWhenThePersonIsNotInTheListAnyMore() = runTest(dispatcher) {
        store.commit { it.forAccount("kasia").withSwipe("dawna_znajoma", SwipeDecision.Match) }
        fill("anna_test")
        val vm = viewModel(loggedInSession(dispatcher))
        advanceUntilIdle()
        assertEquals(listOf("dawna_znajoma"), vm.current.matches.map { it.username })
        assertNull(vm.current.matches.single().avatarUrl)
    }
}
