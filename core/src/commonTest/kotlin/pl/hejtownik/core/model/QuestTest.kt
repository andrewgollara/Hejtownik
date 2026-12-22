package pl.hejtownik.core.model

import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class QuestTest {

    private fun decode(text: String): UserQuest = HejtoJson.default.decodeFromString(UserQuest.serializer(), text)

    @Test
    fun aFullItemReadsEveryField() {
        val q = decode(
            """{"uuid":"u1","status":"completed","progress":50,"created_at":"2026-12-19T08:00:00+01:00","expired_at":"2026-12-20T08:00:00+01:00",
            "completed_at":"2026-12-19T12:30:00+01:00","rewarded_at":"2026-12-19T12:30:05+01:00",
            "quest":{"name":"Zdobądź 50 piorunów","description":"d","threshold":50,"scores":100}}""",
        )
        assertEquals(QuestStatus.Completed, q.status)
        assertEquals(50, q.progress)
        assertEquals(Instant.parse("2026-12-19T07:00:00Z"), q.createdAt)
        assertEquals(Instant.parse("2026-12-19T11:30:00Z"), q.completedAt)
        assertEquals("Zdobądź 50 piorunów", q.name)
        assertEquals(50, q.threshold)
        assertEquals(100, q.points)
    }

    @Test
    fun anEmptyObjectIsAnItemWithSafeDefaults() {
        val q = decode("{}")
        assertEquals(QuestStatus.Unknown, q.status)
        assertEquals(0, q.progress)
        assertNull(q.createdAt)
        assertNull(q.expiredAt)
        assertEquals("", q.name)
        assertEquals(0, q.threshold)
        assertEquals(0, q.points)
    }

    @Test
    fun oddValuesNeverFailTheItem() {
        val q = decode("""{"status":"archived-by-the-future","progress":"7","created_at":"not a date","expired_at":5,"quest":[]}""")
        assertEquals(QuestStatus.Unknown, q.status)
        assertEquals(0, q.progress, "a text where a number is due is zero, not a failure")
        assertNull(q.createdAt)
        assertNull(q.expiredAt)
        assertEquals("", q.name, "PHP sends an empty object as []")
    }

    @Test
    fun nullsAndNumericTextAreTolerated() {
        val q = decode("""{"status":null,"progress":null,"quest":{"name":null,"description":null,"threshold":null,"scores":null}}""")
        assertEquals(QuestStatus.Unknown, q.status)
        assertEquals("", q.name)
        assertEquals(0, q.threshold)
    }

    @Test
    fun statusIsCaseInsensitiveAndUnknownIsTheFallback() {
        assertEquals(QuestStatus.Active, QuestStatus.fromWire(" Active "))
        assertEquals(QuestStatus.Expired, QuestStatus.fromWire("expired"))
        assertEquals(QuestStatus.Unknown, QuestStatus.fromWire("pending"))
        assertEquals(QuestStatus.Unknown, QuestStatus.fromWire(null))
    }

    @Test
    fun theHandMadeFixtureDecodesIncludingTheOddLastItem() {
        val page = HejtoJson.default.decodeFromString(pl.hejtownik.core.api.Page.serializer(UserQuest.serializer()), readFixture("quests_page1_hand_made.json"))
        assertEquals(listOf(QuestStatus.Active, QuestStatus.Completed, QuestStatus.Expired, QuestStatus.Unknown), page.items.map { it.status })
    }
}

class QuestSettingsTest {
    private fun settings(json: String) = HejtoJson.default.decodeFromString(AccountSettingsWire, json)

    @Test
    fun questsAreOffOnlyWhenTheServerSaidSo() {
        assertEquals(true, settings("""{"enable_quests":false}""").questsTurnedOff)
        assertEquals(false, settings("""{"enable_quests":true}""").questsTurnedOff)
        assertEquals(false, settings("""{}""").questsTurnedOff, "a key left out is the default, not the account's choice")
        assertEquals(false, settings("""{"enable_quests":null}""").questsTurnedOff)
        assertEquals(false, AccountSettings(enableQuests = false).copy(sentKeys = emptySet()).questsTurnedOff)
    }
}
