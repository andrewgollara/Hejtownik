package pl.hejtownik.android.trends

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import pl.hejtownik.android.commandcenter.HistoryGeneration
import pl.hejtownik.android.commandcenter.RequestUsageMemory
import pl.hejtownik.core.livewatch.DayUsage
import pl.hejtownik.android.detail.MemorySecretStore
import pl.hejtownik.android.detail.guestWhoCanLogIn
import pl.hejtownik.android.detail.loggedInSession
import pl.hejtownik.core.auth.Credentials
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.livewatch.HistoryCell
import pl.hejtownik.android.settings.CommandCenterSettings
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.MemoryLocalSettings
import pl.hejtownik.core.livewatch.HistoryMetric
import pl.hejtownik.core.livewatch.LiveHistory
import pl.hejtownik.core.livewatch.LiveHistoryCodec
import pl.hejtownik.core.livewatch.HistorySnapshot
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SecretHistoryVaultTest {
    private val dispatcher = StandardTestDispatcher()
    private val secrets = MemorySecretStore()
    private val vault = SecretHistoryVault(secrets)
    private val snapshot = HistorySnapshot(
        fine = listOf(HistoryCell(HistoryMetric.Posts.id, bucket = 5_000_000, value = 4)),
        hourly = listOf(HistoryCell(HistoryMetric.Posts.id, bucket = 400_000, value = 4, observed = 1)),
        since = 1_800_000_000_000,
    )

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theHistoryLivesInItsOwnStoreAndNeverInTheSecretsOfTheSession() = runTest {
        val session = MemorySecretStore()
        val own = MemorySecretStore()
        val separate = SecretHistoryVault(own, legacy = session)
        separate.save(snapshot, separate.generation.value)

        assertNotNull(own.read(SecretHistoryVault.KEY))
        assertNull(session.read(SecretHistoryVault.KEY))
        assertNull(session.read(SecretHistoryVault.LEGACY_KEY))
    }

    @Test
    fun anOldCopyInTheSecretsFileIsMovedOnTheFirstLoadAndDeleted() = runTest {
        val session = MemorySecretStore()
        val own = MemorySecretStore()
        session.write(SecretHistoryVault.LEGACY_KEY, LiveHistoryCodec.encode(snapshot))
        val separate = SecretHistoryVault(own, legacy = session)

        assertEquals(snapshot, separate.load())

        assertNull(session.read(SecretHistoryVault.LEGACY_KEY))
        assertNotNull(own.read(SecretHistoryVault.KEY))
        assertEquals(snapshot, SecretHistoryVault(own, legacy = session).load())
    }

    @Test
    fun anOldCopyIsDeletedEvenWhenTheOwnFileAlreadyHoldsANewerOne() = runTest {
        val session = MemorySecretStore()
        val own = MemorySecretStore()
        session.write(SecretHistoryVault.LEGACY_KEY, LiveHistoryCodec.encode(snapshot.copy(since = 1)))
        own.write(SecretHistoryVault.KEY, LiveHistoryCodec.encode(snapshot))
        val separate = SecretHistoryVault(own, legacy = session)

        assertEquals(snapshot, separate.load())
        assertNull(session.read(SecretHistoryVault.LEGACY_KEY))
    }

    @Test
    fun aWipeAndALogoutDeleteBothTheOwnValueAndAnOldCopy() = runTest {
        val session = MemorySecretStore()
        val own = MemorySecretStore()
        val separate = SecretHistoryVault(own, legacy = session)
        own.write(SecretHistoryVault.KEY, LiveHistoryCodec.encode(snapshot))
        session.write(SecretHistoryVault.LEGACY_KEY, LiveHistoryCodec.encode(snapshot))
        separate.wipe()
        assertNull(own.read(SecretHistoryVault.KEY))
        assertNull(session.read(SecretHistoryVault.LEGACY_KEY))

        own.write(SecretHistoryVault.KEY, LiveHistoryCodec.encode(snapshot))
        session.write(SecretHistoryVault.LEGACY_KEY, LiveHistoryCodec.encode(snapshot))
        separate.endAccount()
        assertNull(own.read(SecretHistoryVault.KEY))
        assertNull(session.read(SecretHistoryVault.LEGACY_KEY))
    }

    @Test
    fun theHistoryRoundTripsThroughTheSecretStoreAsOneValue() = runTest {
        vault.save(snapshot, vault.generation.value)

        assertNotNull(secrets.read(SecretHistoryVault.KEY))
        assertEquals(snapshot, vault.load())
    }

    @Test
    fun aDamagedValueIsNoHistory() = runTest {
        secrets.write(SecretHistoryVault.KEY, "{not json")

        assertNull(vault.load())
    }

    @Test
    fun clearingDeletesTheValueAndMovesOnlyTheWipeCounter() = runTest {
        vault.save(snapshot, vault.generation.value)
        vault.wipe()

        assertNull(secrets.read(SecretHistoryVault.KEY))
        assertEquals(HistoryGeneration(1, 0), vault.generation.value)
    }

    @Test
    fun theEndOfAnAccountDeletesTheValueAndMovesBothCounters() = runTest {
        vault.save(snapshot, vault.generation.value)
        vault.endAccount()

        assertNull(secrets.read(SecretHistoryVault.KEY))
        assertEquals(HistoryGeneration(wipes = 1, accounts = 1), vault.generation.value)
    }

    @Test
    fun aSessionFromBeforeAWipeCannotWriteItBack() = runTest {
        val before = vault.generation.value
        vault.wipe()
        vault.save(snapshot, before)

        assertNull(secrets.read(SecretHistoryVault.KEY))
        vault.save(snapshot, vault.generation.value)
        assertNotNull(secrets.read(SecretHistoryVault.KEY))
    }

    @Test
    fun anOversizedHistoryIsNotWritten() = runTest {
        val huge = HistorySnapshot(fine = (1..20_000).map { HistoryCell(HistoryMetric.Posts.id, bucket = it.toLong(), value = it) })
        assertEquals(false, vault.save(huge, vault.generation.value), "reported as not kept, so the session tries again")

        assertNull(secrets.read(SecretHistoryVault.KEY))
    }

    private fun fullestHistory(): LiveHistory {
        val now = Instant.fromEpochMilliseconds(1_800_000_000_000L)
        val history = LiveHistory(object : Clock {
            override fun now(): Instant = now
        })
        val plain = HistoryMetric.entries.filter { !it.labelled }
        var at = now - LiveHistory.COARSE_KEEP + 1.minutes
        while (at <= now) {
            val step = when {
                at < now - LiveHistory.HOURLY_KEEP -> 6.hours
                at < now - LiveHistory.FINE_KEEP -> 1.hours
                else -> 5.minutes
            }
            plain.forEach { history.record(it, 123_456, at = at) }
            at += step
        }
        var bucket = now - LiveHistory.LABEL_KEEP
        while (bucket <= now) {
            for (n in 1..LiveHistory.TOP_LABELS) {
                history.record(HistoryMetric.CommunityPosts, 1000 + n, label = "c".repeat(LiveHistory.MAX_LABEL - 4) + "%04d".format(n), at = bucket)
                history.record(HistoryMetric.TagPosts, 1000 + n, label = "t".repeat(LiveHistory.MAX_LABEL - 4) + "%04d".format(n), at = bucket)
            }
            bucket += 5.minutes
        }
        return history
    }

    @Test
    fun theFullestHistoryNeverLosesItsNumbersWhenTheNamesDoNotFit() = runTest {
        val history = fullestHistory()
        val whole = history.snapshot()
        assertTrue(whole.fine.any { it.label != null })
        assertTrue(LiveHistoryCodec.encode(whole.withoutLabels()).length <= SecretHistoryVault.MAX_CHARS, "the numbers alone always fit")

        assertEquals(true, vault.save(whole, vault.generation.value))

        val kept = vault.load()!!
        assertEquals(whole.withoutLabels(), kept.withoutLabels(), "every number is there")
        val keptText = secrets.read(SecretHistoryVault.KEY)!!
        assertTrue(keptText.length <= SecretHistoryVault.MAX_CHARS)

        assertTrue(kept == whole || kept == whole.withoutLabels())
    }

    @Test
    fun aSnapshotThatFitsKeepsItsNames() = runTest {
        val history = LiveHistory(object : Clock {
            override fun now(): Instant = Instant.fromEpochMilliseconds(1_800_000_000_000L)
        })
        history.record(HistoryMetric.Posts, 3)
        history.record(HistoryMetric.TagPosts, 2, label = "rower")

        assertEquals(true, vault.save(history.snapshot(), vault.generation.value))

        assertEquals(history.snapshot(), vault.load())
        assertTrue(vault.load()!!.fine.any { it.label == "rower" })
    }

    @Test
    fun theStoredTextHoldsNumbersAndMetricNamesOnly() = runTest {
        vault.save(snapshot, vault.generation.value)

        val text = secrets.read(SecretHistoryVault.KEY)!!
        assertTrue(Regex("""[A-Za-z_]+""").findAll(text).map { it.value }.toSet().all { it in setOf("fine", "metric", "posts", "bucket", "value", "hourly", "observed", "since", "version", "coarse") }, text)
    }

    private val settings = MemoryLocalSettings(LocalSettings(commandCenter = CommandCenterSettings(staffBreakdown = true)))

    private fun TestScope.forget(session: SessionManager) {
        HistoryForgetter(session, vault, settings, backgroundScope).start()
        runCurrent()
    }

    private val optIn get() = settings.settings.value.commandCenter.staffBreakdown

    @Test
    fun aLogoutDeletesTheHistory() = runTest(dispatcher) {
        val session = loggedInSession(dispatcher)
        vault.save(snapshot, vault.generation.value)
        forget(session)
        assertNotNull(secrets.read(SecretHistoryVault.KEY), "logged in: kept")
        settings.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = true)) }
        assertTrue(optIn, "a logged-in admin's switch stays")

        session.logout()
        runCurrent()

        assertNull(secrets.read(SecretHistoryVault.KEY))
        assertEquals(1, vault.generation.value.accounts)
        assertEquals(false, optIn, "the breakdown switch does not outlive the account")
    }

    @Test
    fun aLogoutAndAnotherAccountAlsoForgetTheRequestBudgetKeptInMemory() = runTest(dispatcher) {
        val usage = RequestUsageMemory()
        val session = guestWhoCanLogIn(dispatcher)
        HistoryForgetter(session, vault, settings, backgroundScope, usage).start()
        runCurrent()
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        usage.keep("kasia", DayUsage(20_726L, 300))
        assertNotNull(usage.restoreFor("kasia"), "logged in: kept")

        session.logout()
        runCurrent()
        assertNull(usage.restoreFor("kasia"), "a logout forgets the count")

        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        usage.keep("kasia", DayUsage(20_726L, 300))
        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()
        assertNull(usage.restoreFor("kasia"), "another account never inherits it")
    }

    @Test
    fun anotherAccountStartsWithNoHistory() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        forget(session)
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        vault.save(snapshot, vault.generation.value)
        assertNotNull(secrets.read(SecretHistoryVault.KEY))

        settings.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = true)) }
        session.logout()
        runCurrent()
        assertEquals(false, optIn, "off right after the logout")
        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()

        assertNull(secrets.read(SecretHistoryVault.KEY))
        assertEquals(false, optIn)
    }

    @Test
    fun anotherAccountLoggingInWithoutALogoutAlsoSwitchesTheBreakdownOff() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        forget(session)
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        settings.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = true)) }

        session.login(Credentials("ola", "not-a-real-password"))
        runCurrent()

        assertEquals(false, optIn)
    }

    @Test
    fun theSameAccountLoggingInAgainDoesNotSwitchItOff() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        forget(session)
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        settings.update { it.copy(commandCenter = it.commandCenter.copy(staffBreakdown = true)) }

        session.login(Credentials("Kasia", "not-a-real-password"))
        runCurrent()

        assertTrue(optIn)
    }

    @Test
    fun theSameAccountLoggingInAgainKeepsNothingEitherAfterALogout() = runTest(dispatcher) {
        val session = guestWhoCanLogIn(dispatcher)
        forget(session)
        session.login(Credentials("kasia", "not-a-real-password"))
        runCurrent()
        assertEquals(1, vault.generation.value.accounts, "the guest start deleted what was left, and the first login deletes nothing more")
        vault.save(snapshot, vault.generation.value)
        assertNotNull(secrets.read(SecretHistoryVault.KEY))
    }

    @Test
    fun aStartWithNobodyLoggedInDeletesWhatWasLeft() = runTest(dispatcher) {
        vault.save(snapshot, vault.generation.value)
        forget(pl.hejtownik.android.detail.guestSession(dispatcher))

        assertNull(secrets.read(SecretHistoryVault.KEY))
    }
}
