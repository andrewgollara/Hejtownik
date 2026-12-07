package pl.hejtownik.android.messages.notify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ShortcutCleanupTest {

    private class FakeShortcutStore(vararg initial: ShortcutRef) : ShortcutStore {
        val shortcuts = initial.toMutableList()
        val disabled = mutableListOf<String>()
        val calls = mutableListOf<String>()
        var allDynamicRemoved = false

        override fun enumerate(): List<ShortcutRef> = shortcuts.toList()

        override fun push(spec: ShortcutSpec) {
            calls += "push:${spec.id}"
            shortcuts.removeAll { it.id == spec.id }
            shortcuts += ShortcutRef(spec.id, shortcuts.size + 1000L, pinned = false)
        }

        override fun removeLongLived(ids: List<String>) {
            calls += "removeLongLived:${ids.sorted()}"
            shortcuts.removeAll { it.id in ids && !it.pinned }
        }

        override fun disable(ids: List<String>) {
            calls += "disable:${ids.sorted()}"
            disabled += ids
        }

        override fun removeAllDynamic() {
            calls += "removeAllDynamic"
            allDynamicRemoved = true
            shortcuts.removeAll { !it.pinned }
        }
    }

    private fun ref(id: String, at: Long = 1, pinned: Boolean = false) = ShortcutRef(id, at, pinned)

    @Test
    fun theTestBubblesShortcutIsRemovedLikeAnyOther() {
        val spec = assertNotNull(buildTestBubbleSpec(34, TestNotifyStrings)).shortcut
        val store = FakeShortcutStore()
        ShortcutPolicy.pushWithPrune(store, assertNotNull(spec))
        assertEquals(listOf("conv:$TEST_BUBBLE_CONVERSATION"), store.shortcuts.map { it.id })
        ShortcutCleanup.run(store)
        assertTrue(store.shortcuts.isEmpty(), "logout and \"Wyczyść\" leave no trace of the test bubble")
    }

    @Test
    fun everyConversationShortcutIsRemovedWhateverItsKindAndNothingButAPinnedOneIsLeft() {
        val store = FakeShortcutStore(ref("conv:a"), ref("conv:b"), ref("conv:c", pinned = true), ref("conv:d"))
        ShortcutCleanup.run(store)
        assertEquals(listOf("conv:c"), store.shortcuts.map { it.id }, "only the pinned one cannot be removed by the app")
        assertEquals(listOf("conv:c"), store.disabled, "...and that one is disabled, so a tap on it shows nothing of the conversation")
        assertTrue(store.allDynamicRemoved, "plus removeAllDynamicShortcuts as the belt to the braces")
    }

    @Test
    fun theLongLivedRemovalNamesOnlyOurPrefixAndRunsBeforeTheBlanketOne() {
        val store = FakeShortcutStore(ref("conv:a"), ref("conv:b"), ref("notours"), ref("conv:"), ref("CONV:x"))
        ShortcutCleanup.run(store)
        val removal = store.calls.first { it.startsWith("removeLongLived") }
        assertEquals("removeLongLived:[conv:, conv:a, conv:b]", removal)
        assertTrue(store.calls.indexOf(removal) < store.calls.indexOf("removeAllDynamic"))
        assertTrue(store.disabled.isEmpty())
    }

    @Test
    fun anEmptyStoreStillGetsTheBlanketRemovalAndNoPointlessCalls() {
        val store = FakeShortcutStore()
        ShortcutCleanup.run(store)
        assertEquals(listOf("removeAllDynamic"), store.calls)
    }

    @Test
    fun pushingPrunesTheOldestFirstThenPushes() {
        val store = FakeShortcutStore(*(1..ShortcutPolicy.MAX_CONVERSATION_SHORTCUTS).map { ref("conv:c$it", it.toLong()) }.toTypedArray())
        val spec = requireNotNull(ShortcutPolicy.build("fresh", "anna_test", 34, TestNotifyStrings))
        ShortcutPolicy.pushWithPrune(store, spec)
        assertEquals("removeLongLived:[conv:c1]", store.calls[0])
        assertEquals("push:conv:fresh", store.calls[1])
        assertEquals(ShortcutPolicy.MAX_CONVERSATION_SHORTCUTS, store.shortcuts.size)
    }

    @Test
    fun pushingAnExistingConversationPrunesNothing() {
        val store = FakeShortcutStore(ref("conv:c1", 1), ref("conv:c2", 2))
        val spec = requireNotNull(ShortcutPolicy.build("c1", "anna_test", 34, TestNotifyStrings))
        ShortcutPolicy.pushWithPrune(store, spec)
        assertEquals(listOf("push:conv:c1"), store.calls)
    }

    @Test
    fun theCleanupOfTheAppTakesDownNotificationsShortcutsAndDraftsAndLeavesNothingEnumerable() {
        val store = FakeShortcutStore(ref("conv:a"), ref("conv:b", pinned = true), ref("conv:c"))
        val drafts = pl.hejtownik.android.messages.DraftStore().also { it.put("a", "niewysłane") }
        var cancelled = 0
        val cleanup = pl.hejtownik.android.messages.DefaultMessagingCleanup({ cancelled++ }, store, drafts)
        cleanup.cancelNotifications()
        cleanup.removeShortcutsAndDrafts()
        assertEquals(1, cancelled)
        assertEquals(listOf("conv:b"), store.shortcuts.map { it.id }, "only the pinned one remains, and it is disabled")
        assertEquals(listOf("conv:b"), store.disabled)
        kotlin.test.assertNull(drafts.take("a"), "no draft survives")
    }
}
