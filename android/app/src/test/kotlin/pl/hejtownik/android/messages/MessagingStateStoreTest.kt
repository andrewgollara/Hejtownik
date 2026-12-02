package pl.hejtownik.android.messages

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import pl.hejtownik.core.model.MessagingAccess
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class MessagingStateStoreTest {

    private val dir = createTempDirectory("hejtownik-messages-state").toFile()
    private val scopes = mutableListOf<CoroutineScope>()
    private val file = File(dir, "state.preferences_pb")

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        dir.deleteRecursively()
    }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }

    private class InMemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private val disk = InMemoryPreferences()

    private fun open(over: DataStore<Preferences> = disk): DataStoreMessagingState = DataStoreMessagingState.open(over, newScope())

    @Test
    fun theDefaultsAreTheQuietOnes() {
        val state = MessagingState()
        assertNull(state.account)
        assertEquals(MessagingAccess.Unknown, state.access)
        assertFalse(state.baselined)
        assertFalse(state.cardDismissed)
        assertFalse(state.bubbleOffered, "the bubble offer has not been made")
        assertTrue(state.announced.isEmpty())
    }

    @Test
    fun aStateBelongsToOneAccountAndAnotherAccountGetsAnEmptyOne() {
        val state = MessagingState(account = "kasia", access = MessagingAccess.Verified, baselined = true).withSeen("c1", "m1")
        assertEquals(state, state.forAccount("KASIA"), "the account name is compared without case")
        val other = state.forAccount("ola")
        assertEquals(MessagingState(account = "ola"), other, "no verdict, no baseline, no dedupe list of the last account")
        assertEquals(MessagingState(account = null), state.forAccount(null), "nobody is an empty state")
    }

    @Test
    fun theAnnouncedListIsBoundedAndTheOldestGoFirst() {
        var state = MessagingState(account = "kasia")
        for (i in 1..60) state = state.withSeen("c$i", "m$i")
        assertEquals(MessagingState.MAX_ANNOUNCED, state.announced.size)
        assertFalse("c1" in state.announced && "c10" in state.announced, "the oldest are dropped")
        assertEquals("m60", state.announced["c60"])
        assertEquals("c60", state.announced.keys.last())

        state = state.withSeen("c20", "m20x")
        assertEquals("c20", state.announced.keys.last())
        assertEquals(MessagingState.MAX_ANNOUNCED, state.announced.size)
    }

    @Test
    fun theStateNeverPrintsMoreThanCounts() {
        val text = MessagingState(account = "kasia_secret_name").withSeen("c1", "m1").toString()
        assertFalse("kasia_secret_name" in text || "c1" in text || "m1" in text, text)
    }

    @Test
    fun theStateSurvivesARestart() = runBlocking {
        val first = open()
        first.commit {
            MessagingState(
                account = "kasia",
                access = MessagingAccess.NoAccess(Instant.fromEpochMilliseconds(1_700_000_000_000)),
                cardDismissed = true,
                bubbleOffered = true,
                baselined = true,
                notBefore = Instant.fromEpochMilliseconds(1_800_000_000_000),
                unreadConversations = 3,
                unreadNotifications = 5,
                repliesWatermark = Instant.fromEpochMilliseconds(1_750_000_000_000),
            ).withSeen("c1", "m1").withSeen("c2", "m2")
        }
        val second = open()
        assertEquals(first.state.value, second.state.value)
        assertEquals(listOf("c1", "c2"), second.state.value.announced.keys.toList(), "the order (oldest first) is kept")
    }

    @Test
    fun aVerifiedVerdictAndAnUnknownOneRoundTrip() = runBlocking {
        for (access in listOf(MessagingAccess.Verified, MessagingAccess.Unknown, MessagingAccess.NoAccess(null))) {
            open().commit { MessagingState(account = "kasia", access = access) }
            assertEquals(access, open().state.value.access, "$access")
        }
    }

    @Test
    fun updateIsSavedInTheBackgroundAndCommitBeforeItReturns() = runBlocking {
        val store = open()
        store.commit { it.copy(account = "kasia", access = MessagingAccess.Verified) }

        assertEquals(MessagingAccess.Verified, open().state.value.access)
    }

    private class GatedPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        private val lock = kotlinx.coroutines.sync.Mutex()
        val firstEntered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        private var calls = 0
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (calls++ == 0) {
                firstEntered.complete(Unit)
                gate.await()
            }
            return lock.withLock {
                val next = transform(state.value)
                state.value = next
                next
            }
        }
    }

    @Test
    fun aStaleQueuedUpdateNeverLandsAfterALaterCommitOrLogoutReset() = runBlocking {
        val gated = GatedPreferences()
        val store = open(gated)

        store.update { MessagingState(account = "kasia", access = MessagingAccess.Verified, baselined = true).withSeen("c1", "m1") }
        gated.firstEntered.await()

        store.commit { MessagingState() }

        gated.gate.complete(Unit)
        kotlinx.coroutines.delay(500)
        assertEquals(MessagingState(), open(gated).state.value, "the disk holds the newest state (the reset), not the older update that was queued first")
        assertEquals(MessagingState(), store.state.value)
    }

    @Test
    fun damagedOrUnknownValuesReadAsTheQuietDefaults() = runBlocking {
        val raw = disk
        raw.edit {
            it[stringPreferencesKey("access")] = "banana"
            it[stringPreferencesKey("announced")] = "c1:m1,,not an id:x,c2,:m3,c4:m 4,c5:m5:extra,c6:m6"
            it[stringPreferencesKey("account")] = ""
        }
        val state = open().state.value
        assertEquals(MessagingAccess.Unknown, state.access, "an unknown verdict word is not a verdict")
        assertNull(state.account)
        assertEquals(setOf("c1", "c6"), state.announced.keys, "only well-formed id pairs are believed: ${state.announced}")
    }

    @Test
    fun aHugeAnnouncedListOnDiskIsCutToTheBound() = runBlocking {
        disk.edit { it[stringPreferencesKey("announced")] = (1..500).joinToString(",") { "c$it:m$it" } }
        val state = open().state.value
        assertTrue(state.announced.size <= MessagingState.MAX_ANNOUNCED)
    }

    @Test
    fun aDamagedFileIsReplacedByAnEmptyStateNotACrash() = runBlocking {
        file.writeBytes(byteArrayOf(1, 2, 3, 42, 99, -1))
        val scope = newScope()
        val store = DataStoreMessagingState.open(DataStoreMessagingState.messagesStateDataStore(scope) { file }, scope)
        assertEquals(MessagingState(), store.state.value, "an empty state, not a crash")
        store.commit { it.copy(account = "kasia") }
        assertEquals("kasia", store.state.value.account, "and the replaced file takes a write")
        assertTrue(file.length() > 0, "and holds it")
    }

    @Test
    fun theFileHoldsIdsCountsAndTimesAndNoTextOrNames() = runBlocking {
        val raw = disk
        val store = open()
        store.commit { MessagingState(account = "kasia", access = MessagingAccess.Verified).withSeen("c1", "m1") }
        val keys = raw.data.first().asMap().keys.map { it.name }.toSet()
        assertEquals(
            setOf("account", "access", "card_dismissed", "bubble_offered", "baselined", "unread_conversations", "unread_notifications", "announced"),
            keys,
            "the keys of the file: nothing that could hold a message, an excerpt or another person's name",
        )
    }

    @Test
    fun theAccessStoreWritesTheVerdictThroughAndAColdStartReadsItBack() {
        val state = MemoryMessagingState()
        val first = MessagingAccessStore(persist = state)
        first.bind("kasia")
        first.set("kasia", MessagingAccess.Verified)
        assertEquals(MessagingAccess.Verified, state.state.value.access)
        assertEquals("kasia", state.state.value.account)

        val cold = MessagingAccessStore(persist = state)
        assertEquals(MessagingAccess.Unknown, cold.access.value, "nothing is known before bind")
        cold.bind("kasia")
        assertEquals(MessagingAccess.Verified, cold.access.value)
        assertFalse(cold.mayProbe(), "a verified verdict is not asked again")
    }

    @Test
    fun anotherAccountNeverInheritsTheVerdictOfTheLastOne() {
        val state = MemoryMessagingState(MessagingState(account = "kasia", access = MessagingAccess.Verified).withSeen("c1", "m1"))
        val store = MessagingAccessStore(persist = state)
        store.bind("ola")
        assertEquals(MessagingAccess.Unknown, store.access.value)
        assertEquals(MessagingState(account = "ola"), state.state.value, "the persisted state restarts for the new account")
    }

    @Test
    fun aLateVerdictForAnAccountThatLeftIsNotPersisted() {
        val state = MemoryMessagingState()
        val store = MessagingAccessStore(persist = state)
        store.bind("kasia")
        store.bind("ola")
        store.set("kasia", MessagingAccess.Verified)
        assertEquals(MessagingAccess.Unknown, state.state.value.access)
        assertEquals("ola", state.state.value.account)
    }

    @Test
    fun theForegroundRecordsWhatItShowedForTheLoggedInAccountOnly() {
        val state = MemoryMessagingState(MessagingState(account = "kasia"))
        val seen = MessageSeen(state)
        seen.listShown(null, listOf(conversation("c0")))
        assertTrue(state.state.value.announced.isEmpty(), "a guest records nothing")

        seen.listShown("kasia", listOf(conversation("c1", last = message("m1")), conversation("c2", last = null)))
        assertEquals(mapOf("c1" to "m1"), state.state.value.announced)

        seen.messageShown("kasia", "c1", "m9")
        assertEquals("m9", state.state.value.announced["c1"])
    }
}
