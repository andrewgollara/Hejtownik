package pl.hejtownik.android.nav

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class MainDestinationTest {

    @Test
    fun everyTopLevelKeyRoundTripsThroughJson() {
        for (key in mainTabs) {
            val json = Json.encodeToString(MainDestination.serializer(), key)
            assertEquals(key, Json.decodeFromString(MainDestination.serializer(), json), json)
        }
    }

    @Test
    fun tabOrderIsFeedNotificationsProfile() {
        assertEquals(listOf(MainDestination.Feed, MainDestination.Notifications, MainDestination.Profile), mainTabs)
    }

    @Test
    fun everyTabHasItsOwnTitle() {
        val titles = mainTabs.map { it.titleRes }
        assertEquals(titles.size, titles.toSet().size, "each tab has a distinct title resource")
    }
}
