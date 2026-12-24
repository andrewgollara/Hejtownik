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
        assertEquals(7, q.progress, "a number written as text is read")
        assertNull(q.createdAt)
        assertNull(q.expiredAt)
        assertEquals("", q.name, "PHP sends an empty object as []")
    }

    @Test
    fun numbersAsTextAndDecimalsAreRead() {
        val q = decode("""{"progress":" 12 ","quest":{"threshold":"30","scores":"50.0"}}""")
        assertEquals(12, q.progress)
        assertEquals(30, q.threshold)
        assertEquals(50, q.points, "a whole decimal, even as text, is that number")
        val d = decode("""{"progress":12.0,"quest":{"threshold":30.0,"scores":1.5e1}}""")
        assertEquals(12, d.progress)
        assertEquals(30, d.threshold)
        assertEquals(15, d.points)
    }

    @Test
    fun numbersThatAreNotWholeOrNotNumbersAreZero() {
        val q = decode("""{"progress":"abc","quest":{"threshold":2.5,"scores":"NaN"}}""")
        assertEquals(0, q.progress)
        assertEquals(0, q.threshold, "a fraction is not a count")
        assertEquals(0, q.points)
        assertEquals(0, decode("""{"progress":"99999999999"}""").progress, "beyond Int is not a count either")
        assertEquals(0, decode("""{"progress":true}""").progress)
        assertEquals(0, decode("""{"progress":{"a":1}}""").progress)
        assertEquals(0, decode("""{"progress":-1}""").progress, "a count is never negative")
    }

    @Test
    fun unknownFieldsAtEveryLevelAreIgnored() {
        val q = decode(
            """{"uuid":"u1","status":"active","progress":3,"reward":{"xp":5},"tags":["a"],"future":null,
            "quest":{"name":"N","description":"D","threshold":10,"scores":20,"type":"give_likes","icon":"x","meta":{"k":[1,2]}}}""",
        )
        assertEquals("u1", q.uuid)
        assertEquals(3, q.progress)
        assertEquals("N", q.name)
        assertEquals(10, q.threshold)
        assertEquals(20, q.points)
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
