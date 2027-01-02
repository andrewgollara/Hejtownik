package pl.hejtownik.android.quests.widget

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import pl.hejtownik.android.quests.QuestNow
import pl.hejtownik.android.quests.TestClock
import pl.hejtownik.android.quests.userQuest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class QuestWidgetPublisherTest {
    private val store = MemoryWidgetStore()
    private val host = FakeHost()
    private var user: String? = "ola"

    private fun TestScope.publisher() = StoringQuestWidgetPublisher(
        store = store, host = host, scope = this, account = { user }, clock = TestClock(QuestNow),
    )

    @Test
    fun aSnapshotIsStampedWithTheAccountOfTheSession() = runTest(StandardTestDispatcher()) {
        publisher().published(listOf(userQuest()), questsOff = false)
        advanceUntilIdle()
        assertEquals("ola", store.stored?.account)
        assertEquals(1, host.refreshes)
    }

    @Test
    fun aWriteAfterTheUserChangedIsDropped() = runTest(StandardTestDispatcher()) {
        publisher().published(listOf(userQuest()), questsOff = false)
        user = "ala"
        advanceUntilIdle()
        assertNull(store.stored)
        assertEquals(0, host.refreshes)
    }

    @Test
    fun aGuestPublishesNothing() = runTest(StandardTestDispatcher()) {
        user = null
        publisher().published(listOf(userQuest()), questsOff = false)
        advanceUntilIdle()
        assertNull(store.stored)
    }

    @Test
    fun withoutAWidgetNothingIsStored() = runTest(StandardTestDispatcher()) {
        host.placed = false
        publisher().published(listOf(userQuest()), questsOff = false)
        advanceUntilIdle()
        assertNull(store.stored)
    }
}
