package pl.hejtownik.android.messages.notify

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PendingIntentSpecTest {

    private fun open(uuid: String) = assertNotNull(PendingIntentSpec.openConversation(uuid))

    @Test
    fun theIdentityIsAPrivateDataUriPerConversation() {
        val spec = open("abc-123")
        assertEquals("hejtownik-internal://conv/abc-123", spec.identityUri)
        assertEquals("conv", spec.identityHost)
        assertEquals("abc-123", spec.identityPath)
        assertEquals(PendingIntentTarget.ConversationActivity, spec.target)
    }

    @Test
    fun twoConversationsAreNeverTheSamePendingIntent() {
        val a = open("aaa")
        val b = open("bbb")
        assertFalse(a.filterEquals(b), "different data: not filterEquals")
        assertTrue(a.filterEquals(open("aaa")), "the same conversation is the same intent (it is replaced, not duplicated)")

        val ids = (1..200).map { "conversation-$it" }
        val keys = ids.map { open(it).filterKey }
        assertEquals(ids.size, keys.toSet().size)
    }

    @Test
    fun theRepliesSummaryDiffersFromEveryConversationAndGoesToTheMainActivity() {
        val replies = PendingIntentSpec.openReplies()
        assertFalse(replies.filterEquals(open("replies")), "even a conversation that happens to be called replies")
        assertEquals(PendingIntentTarget.MainActivity, replies.target)
        assertEquals("hejtownik-internal://replies", replies.identityUri)
        assertNull(replies.identityPath)
    }

    @Test
    fun theWidgetsIntentOpensWyzwaniaThroughTheMainActivityWithNothingToReadBack() {
        val quests = PendingIntentSpec.openQuests()
        assertEquals(PendingIntentTarget.MainActivity, quests.target)
        assertEquals("pl.hejtownik.app.internal.OPEN_QUESTS", quests.action)
        assertEquals("hejtownik-internal://quests", quests.identityUri)
        assertNull(quests.identityPath)
        assertNull(quests.conversation)
        assertNull(quests.openWord)
        assertFalse(quests.mutable)
        assertTrue(quests.isPendingIntent)
        assertFalse(quests.filterEquals(PendingIntentSpec.openReplies()))
        assertFalse(quests.filterEquals(PendingIntentSpec.openApp()))
        assertFalse(quests.filterEquals(open("quests")))
    }

    @Test
    fun everyKindHasItsOwnActionSoKindsOfOneConversationNeverCollide() {
        val actions = PendingIntentKind.entries.map { it.action }
        assertEquals(actions.size, actions.toSet().size)
        assertTrue(actions.all { it.startsWith("pl.hejtownik.app.internal.") }, "private action strings")
    }



    private val conversationKinds = listOf(
        "open" to { id: String -> PendingIntentSpec.openConversation(id) },
        "reply" to { id: String -> PendingIntentSpec.reply(id) },
        "markRead" to { id: String -> PendingIntentSpec.markReadAction(id) },
        "bubble" to { id: String -> PendingIntentSpec.bubble(id) },
        "shortcut" to { id: String -> PendingIntentSpec.shortcut(id) },
    )

    @Test
    fun forEveryKindTwoConversationsAreNeverTheSamePendingIntent() {
        for ((name, make) in conversationKinds) {
            val ids = (1..200).map { "conversation-$it" }
            val specs = ids.map { assertNotNull(make(it), "$name $it") }
            assertEquals(ids.size, specs.map { it.filterKey }.toSet().size, "$name: 200 conversations, 200 different identities")
            for (i in 0 until 40) for (j in i + 1 until 40) assertFalse(specs[i].filterEquals(specs[j]), "$name: ${ids[i]} vs ${ids[j]} must not be filterEquals")
            assertTrue(assertNotNull(make("aaa")).filterEquals(assertNotNull(make("aaa"))), "$name: the same conversation is the same intent (replaced, not duplicated)")
        }
    }

    @Test
    fun theKindsOfOneConversationNeverCollideWithEachOther() {
        val all = conversationKinds.map { (name, make) -> name to assertNotNull(make("same-conversation")) }
        for (a in all.indices) for (b in a + 1 until all.size) {
            assertFalse(all[a].second.filterEquals(all[b].second), "${all[a].first} vs ${all[b].first} of one conversation must not be filterEquals")
        }
        assertEquals(all.size, all.map { it.second.action }.toSet().size, "an action per kind")

        val keys = conversationKinds.flatMap { (_, make) -> (1..50).map { assertNotNull(make("c$it")).filterKey } }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun onlyTheReplyAndTheBubbleAreMutableEveryOtherKindIsImmutable() {
        assertEquals(setOf(PendingIntentKind.Reply, PendingIntentKind.Bubble), PendingIntentKind.entries.filter { it.mutable }.toSet(), "the two the platform requires mutable (RemoteInput, bubble)")
        assertTrue(assertNotNull(PendingIntentSpec.reply("x")).mutable)
        assertTrue(assertNotNull(PendingIntentSpec.bubble("x")).mutable)
        assertFalse(assertNotNull(PendingIntentSpec.markReadAction("x")).mutable)
        assertFalse(assertNotNull(PendingIntentSpec.openConversation("x")).mutable)
        assertFalse(assertNotNull(PendingIntentSpec.shortcut("x")).mutable)
        assertFalse(PendingIntentSpec.openReplies().mutable)
    }

    @Test
    fun everyKindIsAddressedToItsOwnExplicitComponent() {
        assertEquals(PendingIntentTarget.ReplyReceiver, assertNotNull(PendingIntentSpec.reply("x")).target)
        assertEquals(PendingIntentTarget.MarkReadReceiver, assertNotNull(PendingIntentSpec.markReadAction("x")).target)
        assertEquals(PendingIntentTarget.ConversationActivity, assertNotNull(PendingIntentSpec.bubble("x")).target)
        assertEquals(PendingIntentTarget.ConversationActivity, assertNotNull(PendingIntentSpec.shortcut("x")).target)
    }

    @Test
    fun theNewKindsRefuseAnIdThatIsNotPlainAndBuildNothing() {
        for (bad in listOf("", " ", "a/b", "a b", "ą", "x".repeat(65), "<script>", "a?b=c", "../x")) {
            for ((name, make) in conversationKinds) assertNull(make(bad), "$name '$bad'")
        }
    }

    @Test
    fun aReceiverMatchesTheActionOfItsOwnKindOnly() {
        assertEquals("pl.hejtownik.app.internal.REPLY", PendingIntentKind.Reply.action)
        assertEquals("pl.hejtownik.app.internal.MARK_READ", PendingIntentKind.MarkRead.action)
        assertTrue(PendingIntentKind.Reply.action != PendingIntentKind.MarkRead.action)
    }

    @Test
    fun theShortcutKindIsTheOnlyOneThatIsNotAPendingIntent() {
        assertEquals(listOf(PendingIntentKind.Shortcut), PendingIntentKind.entries.filterNot { it.isPendingIntent })
    }

    @Test
    fun anIdThatIsNotPlainBuildsNothing() {
        for (bad in listOf("", " ", "a/b", "a b", "a..b/", "ą", "x".repeat(65), "<script>", "a?b=c", "a#b", "../x")) {
            assertNull(PendingIntentSpec.openConversation(bad), "'$bad'")
        }
        assertNotNull(PendingIntentSpec.openConversation("x".repeat(64)))
    }



    @Test
    fun aReceiverReadsTheConversationFromTheIdentityDataAndTheExtraIsOnlyACrossCheck() {
        assertEquals("abc", PendingIntentSpec.parseConversationId("hejtownik-internal://conv/abc", null))
        assertEquals("abc", PendingIntentSpec.parseConversationId("hejtownik-internal://conv/abc", "abc"))
        assertNull(PendingIntentSpec.parseConversationId("hejtownik-internal://conv/abc", "other"), "data and extra disagree: dropped")
        assertNull(PendingIntentSpec.parseConversationId(null, "abc"), "an extra alone is not an identity")
    }

    @Test
    fun anythingThatIsNotOurIdentityUriIsDropped() {
        for (data in listOf(
            "https://www.hejto.pl/conv/abc", "file:///etc/passwd", "content://x/abc", "intent:#Intent;end", "javascript:alert(1)",
            "hejtownik-internal://replies", "hejtownik-internal://conv/", "hejtownik-internal://conv/a/b", "hejtownik-internal://conv/a b",
            "hejtownik-internal://conv/abc?x=1", "hejtownik-internal://CONV/abc", "HEJTOWNIK-INTERNAL://conv/abc", "",
        )) {
            assertNull(PendingIntentSpec.parseConversationId(data, null), "'$data'")
        }
    }

    @Test
    fun aSpecNeverPrintsMoreThanTheKindAndTheId() {
        assertEquals("PendingIntentSpec(kind=OpenConversation, conversation=abc)", open("abc").toString())
    }



    @Test
    fun aTargetIntentIsPerPostAndGoesToTheTargetActivity() {
        val a = assertNotNull(PendingIntentSpec.openPost("wpis-a"))
        val b = assertNotNull(PendingIntentSpec.openPost("wpis-b"))
        assertEquals(PendingIntentTarget.TargetActivity, a.target)
        assertEquals("hejtownik-internal://open-post/wpis-a", a.identityUri)
        assertFalse(a.filterEquals(b))
        assertFalse(a.filterEquals(PendingIntentSpec.openReplies()))
        assertFalse(a.filterEquals(assertNotNull(PendingIntentSpec.openProfile("wpis-a"))), "a profile and a post of the same name differ")
        assertFalse(a.mutable)
    }

    @Test
    fun anOddNameBuildsNoTargetIntent() {
        assertNull(PendingIntentSpec.openPost("a/../b"))
        assertNull(PendingIntentSpec.openPost(".."))
        assertNull(PendingIntentSpec.openProfile("two words"))
    }

    @Test
    fun theIntentMapsToTheRouteTheNotificationNamed() {
        val post = PendingIntentKind.OpenTarget.action
        assertEquals(OpenRequest.Post("wpis-a"), PendingIntentSpec.parseOpen(post, "post", "wpis-a"))
        assertEquals(OpenRequest.Profile("kasia_1"), PendingIntentSpec.parseOpen(post, "profile", "@kasia_1"))
    }

    @Test
    fun aForeignOrOddIntentOpensNothing() {
        val target = PendingIntentKind.OpenTarget.action
        assertNull(PendingIntentSpec.parseOpen(null, "post", "x"))
        assertNull(PendingIntentSpec.parseOpen("android.intent.action.VIEW", "post", "x"))
        assertNull(PendingIntentSpec.parseOpen(target, "post", "../x"))
        assertNull(PendingIntentSpec.parseOpen(target, "post", null))
        assertNull(PendingIntentSpec.parseOpen(target, "notifications", "x"))
        assertNull(PendingIntentSpec.parseOpen(PendingIntentKind.OpenReplies.action, "notifications", null))
        assertNull(PendingIntentSpec.parseOpen(PendingIntentKind.OpenConversation.action, "post", "x"))
    }
}
