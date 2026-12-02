package pl.hejtownik.android.standing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.detail.guestSession
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.android.notifications.UnreadCountRefresher
import pl.hejtownik.android.notifications.UnreadNotificationsStore
import pl.hejtownik.android.profile.FakeUserRepository
import pl.hejtownik.android.account.ViewerStore
import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.api.Embedded
import pl.hejtownik.core.api.Page
import pl.hejtownik.core.model.Account
import pl.hejtownik.core.model.UserBan
import pl.hejtownik.core.model.UserSummary
import pl.hejtownik.core.model.UserWarning
import java.time.ZoneId
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class StandingTest {
    private val dispatcher = StandardTestDispatcher()
    private val users = FakeUserRepository()
    private val warsaw = ZoneId.of("Europe/Warsaw")
    private val now = Instant.parse("2026-11-27T12:00:00+01:00")
    private val clock = object : Clock {
        override fun now() = now
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> page(items: List<T>, number: Int = 1, hasNext: Boolean = false) =
        ApiResult.Ok(Page(page = number, limit = 20, pages = if (hasNext) number + 1 else number, total = items.size, embedded = Embedded(items)))

    private fun warning(uuid: String, reason: String? = "Spam", author: String? = "mod") = UserWarning(
        reason = reason,
        author = author?.let { UserSummary(username = it) },
        uuid = uuid,
        createdAt = Instant.parse("2026-11-01T10:00:00+01:00"),
    )

    @Test
    fun theSheetLoadsTheWarningByItsUuidAndShowsAuthorDayAndReason() = runTest(dispatcher) {
        users.warningByUuid["w1"] = ApiResult.Ok(warning("w1", reason = "  Obraza innych "))
        val vm = WarningSheetViewModel(users) { warsaw }
        assertEquals(WarningSheetState.Hidden, vm.state.value)

        vm.open("w1")
        runCurrent()
        advanceUntilIdle()

        val ui = assertIs<WarningSheetState.Loaded>(vm.state.value).warning
        assertEquals("mod", ui.author)
        assertEquals("1 listopada 2026", ui.day)
        assertEquals("Obraza innych", ui.reason, "surrounding blanks are cut")
        assertEquals(listOf("warning:w1"), users.calls)
        assertFalse("Obraza" in ui.toString(), "the reason is never printed")
    }

    @Test
    fun aFailedWarningIsAnErrorWithARetryAndADismissedSheetIgnoresALateAnswer() = runTest(dispatcher) {
        val vm = WarningSheetViewModel(users) { warsaw }
        vm.open("missing")
        advanceUntilIdle()
        assertIs<WarningSheetState.Failed>(vm.state.value)

        users.warningByUuid["missing"] = ApiResult.Ok(warning("missing"))
        users.warningGate = CompletableDeferred()
        vm.retry("missing")
        runCurrent()
        assertEquals(WarningSheetState.Loading, vm.state.value)
        vm.dismiss()
        users.warningGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(WarningSheetState.Hidden, vm.state.value, "the late answer does not reopen the sheet")
    }

    private suspend fun records(kind: RecordsKind, logged: Boolean = true, viewer: ViewerStore = ViewerStore().also { it.set("kasia") }) =
        AccountRecordsViewModel(kind, users, if (logged) loggedInSession(dispatcher) else guestSession(dispatcher), viewer, clock) { warsaw }

    @Test
    fun aGuestSeesTheLoginHintAndNothingIsAsked() = runTest(dispatcher) {
        val vm = records(RecordsKind.Warnings, logged = false)
        advanceUntilIdle()
        assertEquals(RecordsState.LoggedOut, vm.state.value)
        assertTrue(users.calls.isEmpty())
    }

    @Test
    fun theWarningsListShowsEachWarningAndPagesOnDemand() = runTest(dispatcher) {
        users.warningPages[1] = page(listOf(warning("a"), warning("b", author = null)), hasNext = true)
        users.warningPages[2] = page(listOf(warning("b"), warning("c")), number = 2)
        val vm = records(RecordsKind.Warnings)
        assertEquals(RecordsState.Loading, vm.state.value)
        advanceUntilIdle()
        var content = assertIs<RecordsState.Content>(vm.state.value)
        assertEquals(listOf("a", "b"), content.rows.map { it.id })
        assertEquals("mod", content.rows[0].by)
        assertNull(content.rows[1].by)
        assertTrue(content.hasMore)

        vm.loadMore()
        advanceUntilIdle()
        content = assertIs<RecordsState.Content>(vm.state.value)
        assertEquals(listOf("a", "b", "c"), content.rows.map { it.id }, "a row that comes back is shown once")
        assertFalse(content.hasMore)
        assertEquals(listOf("warnings:1", "warnings:2"), users.calls)
    }

    @Test
    fun noWarningsIsAnEmptyContentNotAnError() = runTest(dispatcher) {
        users.warningPages[1] = page(emptyList<UserWarning>())
        val vm = records(RecordsKind.Warnings)
        advanceUntilIdle()
        assertEquals(RecordsState.Content(emptyList()), vm.state.value)
    }

    @Test
    fun aFailedFirstPageIsAFailureWithRetry() = runTest(dispatcher) {
        val vm = records(RecordsKind.Warnings)
        advanceUntilIdle()
        assertIs<RecordsState.Failed>(vm.state.value)
        users.warningPages[1] = page(listOf(warning("a")))
        vm.retry()
        advanceUntilIdle()
        assertIs<RecordsState.Content>(vm.state.value)
    }

    @Test
    fun theBansListIsTheViewersOwnAndMarksWhichBanIsStillOn() = runTest(dispatcher) {
        users.banPages[1] = page(
            listOf(
                UserBan(reason = "Spam", note = "n", expireAt = Instant.parse("2026-12-01T00:00:00+01:00"), uuid = "b1", createdAt = Instant.parse("2026-11-20T00:00:00+01:00")),
                UserBan(reason = "Stary", expireAt = Instant.parse("2026-01-01T00:00:00+01:00"), uuid = "b2"),
                UserBan(reason = "Na zawsze", uuid = "b3"),
            ),
        )
        val vm = records(RecordsKind.Bans)
        advanceUntilIdle()
        val rows = assertIs<RecordsState.Content>(vm.state.value).rows
        assertEquals(listOf(true, false, true), rows.map { it.active })
        assertEquals("1 grudnia 2026", rows[0].endsAtDay)
        assertNull(rows[2].endsAtDay)
        assertEquals(listOf("bans:kasia:1"), users.calls)
    }

    @Test
    fun theBansListAsksTheAccountForTheNameWhenTheShellDoesNotKnowIt() = runTest(dispatcher) {
        users.account = ApiResult.Ok(Account(username = "ola"))
        users.banPages[1] = page(emptyList<UserBan>())
        val store = ViewerStore()
        val vm = records(RecordsKind.Bans, viewer = store)
        advanceUntilIdle()
        assertIs<RecordsState.Content>(vm.state.value)
        assertEquals(listOf("me", "bans:ola:1"), users.calls)
        assertEquals("ola", store.username.value)
    }

    @Test
    fun anActiveBanBecomesANoticeWithItsEndAndCleanReason() {
        val ban = UserBan(reason = " Spam ", expireAt = Instant.parse("2026-12-01T00:00:00+01:00"))
        val notice = Account(username = "a", activeBan = ban).toBanNotice(now)
        assertEquals(BanNotice(Instant.parse("2026-12-01T00:00:00+01:00"), "Spam"), notice)
        assertFalse("Spam" in notice.toString())
    }

    @Test
    fun aBanThatIsOverIsNoNoticeAndABannedStatusWithoutABanIsOneWithoutAnEnd() {
        val over = UserBan(expireAt = Instant.parse("2026-01-01T00:00:00+01:00"))
        assertNull(Account(username = "a", activeBan = over).toBanNotice(now))
        assertNull(Account(username = "a").toBanNotice(now))
        assertNull(Account(username = "a", status = "new").toBanNotice(now))
        assertEquals(BanNotice(null, null), Account(username = "a", status = "banned").toBanNotice(now))
        assertEquals(BanNotice(null, null), Account(username = "a", activeBan = UserBan()).toBanNotice(now), "a ban without an end is on")
    }

    @Test
    fun theBadgePollFillsTheBanNoticeAndALogoutOrAnotherNameClearsIt() = runTest(dispatcher) {
        val viewer = ViewerStore()
        users.account = ApiResult.Ok(Account(username = "kasia", activeBan = UserBan(reason = "x")))
        UnreadCountRefresher(users, UnreadNotificationsStore(), viewer, clock = clock).refresh()
        assertEquals(BanNotice(null, "x"), viewer.ban.value)

        users.account = ApiResult.Ok(Account(username = "kasia"))
        UnreadCountRefresher(users, UnreadNotificationsStore(), viewer, clock = clock).refresh()
        assertNull(viewer.ban.value, "the ban was lifted")

        viewer.setBan(BanNotice(null, "y"))
        viewer.set("kasia")
        assertEquals(BanNotice(null, "y"), viewer.ban.value, "the same name keeps it")
        viewer.set("jan")
        assertNull(viewer.ban.value, "another name does not inherit it")
        viewer.setBan(BanNotice(null, "z"))
        viewer.set(null)
        assertNull(viewer.ban.value, "a guest has none")
    }
}
