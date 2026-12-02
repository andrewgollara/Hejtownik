package pl.hejtownik.android.messages.notify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShortcutSpecTest {

    private fun spec(sdk: Int, sender: String = "anna_test", uuid: String = "c-1") =
        assertNotNull(ShortcutPolicy.build(uuid, sender, sdk, TestNotifyStrings))

    @Test
    fun theIdIsConvColonUuidAndOnlyForAPlainConversationId() {
        assertEquals("conv:c-1", spec(30).id)
        assertEquals("conv:c-1", ShortcutPolicy.idFor("c-1"))
        assertNull(ShortcutPolicy.idFor("c/1"))
        assertNull(ShortcutPolicy.idFor(""))
        assertNull(ShortcutPolicy.build("a b", "anna_test", 30, TestNotifyStrings))
        assertEquals("c-1", ShortcutPolicy.uuidOf("conv:c-1"))
        assertNull(ShortcutPolicy.uuidOf("other:c-1"))
        assertNull(ShortcutPolicy.uuidOf("conv:a b"))
        assertTrue(ShortcutPolicy.isOurs("conv:whatever"))
        assertFalse(ShortcutPolicy.isOurs("something"))
    }

    @Test
    fun theLabelIsNeutralAtEveryApiLevelSoNoNameReachesALauncher() {
        for (sdk in listOf(28, 29, 30, 31, 32, 33, 34, 36)) {
            val label = spec(sdk, sender = "anna_test").label
            assertEquals("Rozmowa", label, "API $sdk")
            assertFalse("anna" in label)
        }
    }

    @Test
    fun theSpecCarriesNoLauncherExclusionBecauseThePlatformThenRejectsTheShortcutOfAConversationNotification() {

        assertTrue(ShortcutSpec::class.java.declaredFields.none { "xclud" in it.name }, "no exclusion field")
    }

    @Test
    fun theShortcutIsLongLivedHasNoShareTargetAndUsesThePrivateAction() {
        val spec = spec(34)
        assertTrue(spec.longLived)
        assertTrue(spec.categories.isEmpty(), "no share-target category: never offered in the share sheet")
        assertEquals(PendingIntentKind.Shortcut, spec.intent.kind)
        assertEquals("pl.hejtownik.app.internal.SHORTCUT", spec.intent.action)
        assertEquals("hejtownik-internal://conv/c-1", spec.intent.identityUri)
        assertFalse(spec.intent.isPendingIntent)
    }

    @Test
    fun thePersonIsTheCleanedUsernameAndNothingElse() {
        val spec = spec(34, sender = "anna_test")
        assertEquals("anna_test", spec.personKey)
        assertEquals("@anna_test", spec.personName)
        assertEquals("ShortcutSpec(id=conv:c-1)", spec.toString(), "no name in a log line")
    }

    private fun ref(id: String, at: Long, pinned: Boolean = false) = ShortcutRef(id, at, pinned)

    @Test
    fun underTheCapNothingIsPruned() {
        val existing = (1..3).map { ref("conv:c$it", it.toLong()) }
        assertEquals(emptyList(), ShortcutPolicy.idsToPrune(existing, "conv:new", cap = 6))
    }

    @Test
    fun atTheCapTheOldestOnesGoToMakeRoomForTheNewOne() {
        val existing = (1..6).map { ref("conv:c$it", it.toLong()) }.shuffled()
        assertEquals(listOf("conv:c1"), ShortcutPolicy.idsToPrune(existing, "conv:new", cap = 6))
        val over = (1..9).map { ref("conv:c$it", it.toLong()) }
        assertEquals(listOf("conv:c1", "conv:c2", "conv:c3", "conv:c4"), ShortcutPolicy.idsToPrune(over, "conv:new", cap = 6), "down to cap - 1, then the new one fills the last place")
    }

    @Test
    fun anAlreadyKnownConversationReplacesItselfAndPrunesNothing() {
        val existing = (1..6).map { ref("conv:c$it", it.toLong()) }
        assertEquals(emptyList(), ShortcutPolicy.idsToPrune(existing, "conv:c3", cap = 6))
    }

    @Test
    fun shortcutsThatAreNotOursAreNeverPruned() {
        val existing = (1..6).map { ref("conv:c$it", 100L + it) } + ref("other", 1L) + ref("another", 2L)
        assertEquals(listOf("conv:c1"), ShortcutPolicy.idsToPrune(existing, "conv:new", cap = 6))
    }

    @Test
    fun theDefaultCapIsSmallAndPositive() {
        assertTrue(ShortcutPolicy.MAX_CONVERSATION_SHORTCUTS in 1..10)
    }
}
