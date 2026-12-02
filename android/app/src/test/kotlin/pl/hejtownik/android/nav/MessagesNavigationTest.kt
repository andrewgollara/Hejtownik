package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MessagesNavigationTest {

    private fun stack(vararg keys: NavKey): MutableList<NavKey> = mutableListOf(*keys)

    @Test
    fun theMessagesListOpensOnTopOfTheTabAndBackReturnsToIt() {
        val s = stack(MainDestination.Feed, MainDestination.Notifications)
        assertTrue(MainBackStack.openMessages(s))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MainDestination.Notifications, MessagesPage), s)
        assertFalse(MainBackStack.showsShellChrome(s), "the list draws its own bar with a back arrow")
        assertFalse(MainBackStack.openMessages(s), "a double tap is one entry")
        s.removeLastOrNull()
        assertEquals(MainDestination.Notifications, s.last())
    }

    @Test
    fun theDrawerEntryOpensTheMessagesAndAsksNothingOfTheFeed() {
        val s = stack(MainDestination.Feed)
        assertNull(MainDrawer.select(s, DrawerTarget.Messages))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MessagesPage), s)
    }

    @Test
    fun aConversationOpensByAPlainUuidOnly() {
        val s = stack(MainDestination.Feed, MessagesPage)
        assertTrue(MainBackStack.openConversation(s, "3f2a-9b"))
        assertEquals(ConversationPage("3f2a-9b"), s.last())
        assertFalse(MainBackStack.openConversation(s, "3f2a-9b"), "already on top")
        for (bad in listOf("", "../x", "a b", "a/b", "x".repeat(65), "łódź")) {
            assertFalse(MainBackStack.openConversation(s, bad), "'$bad' is not a conversation id")
        }
        assertEquals(3, s.size)
    }

    @Test
    fun theStartScreenIsReplacedByTheConversationSoBackSkipsIt() {
        val s = stack(MainDestination.Feed, UserProfile("anna_test"), StartConversationPage("anna_test"))
        assertTrue(MainBackStack.replaceStartWithConversation(s, "c-1"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, UserProfile("anna_test"), ConversationPage("c-1")), s)
    }

    @Test
    fun theStartScreenIsOnlyReplacedWhenItIsStillOnTop() {
        val s = stack(MainDestination.Feed, UserProfile("anna_test"))
        assertFalse(MainBackStack.replaceStartWithConversation(s, "c-1"), "the person already went back: nothing is pushed")
        assertEquals(2, s.size)
        assertFalse(MainBackStack.replaceStartWithConversation(stack(StartConversationPage("a")), "../bad"))
    }

    @Test
    fun startingAConversationNeedsAPlainUsername() {
        val s = stack(MainDestination.Feed, UserProfile("anna_test"))
        assertTrue(MainBackStack.startConversation(s, "@Anna_Test"))
        assertEquals(StartConversationPage("Anna_Test"), s.last())
        assertFalse(MainBackStack.startConversation(s, "Anna_Test"), "already on top")
        assertFalse(MainBackStack.startConversation(s, "../x"))
        assertEquals(3, s.size)
    }

    @Test
    fun thePickerOpensFromTheListAndIsReplacedByTheStartScreen() {
        val s = stack(MainDestination.Feed, MessagesPage)
        assertTrue(MainBackStack.openNewConversation(s))
        assertFalse(MainBackStack.openNewConversation(s))
        assertTrue(MainBackStack.startConversationFromPicker(s, "anna_test"))
        assertEquals(listOf<NavKey>(MainDestination.Feed, MessagesPage, StartConversationPage("anna_test")), s, "back from the conversation lands on the list, not the picker")
    }

    @Test
    fun theKeysSurviveProcessDeathAndCarryOnlyIds() {
        val keys = listOf(MessagesPage, ConversationPage("c-1"), NewConversationPage, StartConversationPage("anna_test"))
        for (key in keys) {
            val serializer = when (key) {
                is MessagesPage -> MessagesPage.serializer()
                is ConversationPage -> ConversationPage.serializer()
                is NewConversationPage -> NewConversationPage.serializer()
                is StartConversationPage -> StartConversationPage.serializer()
                else -> error("unexpected")
            }
            @Suppress("UNCHECKED_CAST")
            val typed = serializer as kotlinx.serialization.KSerializer<NavKey>
            val json = Json.encodeToString(typed, key)
            assertEquals(key, Json.decodeFromString(typed, json), json)
        }
    }
}
