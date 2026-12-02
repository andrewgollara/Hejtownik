package pl.hejtownik.core.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import pl.hejtownik.core.api.HejtoJson
import pl.hejtownik.core.testing.readFixture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AccountSettingsTest {

    private val json = HejtoJson.default
    private val encodingDefaults = Json { encodeDefaults = true }

    private fun decode(text: String): AccountSettings = json.decodeFromString(AccountSettingsWire, text)

    private val AccountSettings.values get() = copy(sentKeys = null)

    private val defaults = decode(readFixture("account_settings_defaults.json")).values

    @Test
    fun theSchemaDefaultsDecodeAndEqualTheModelsOwnDefaults() {
        assertEquals(AccountSettings(), defaults)
        assertEquals(AccountTheme.Dark, defaults.theme)
        assertEquals(DefaultSort.Hot24h, defaults.defaultSort, "User3 spells the default \"hot-24\", the PATCH schema \"hot-24h\": both are the same sort")
        assertEquals(DefaultPostType.All, defaults.defaultPostType)
        assertTrue(defaults.blurNsfw && defaults.censorSwearWords && defaults.showRanksInComments)
        assertTrue(!defaults.showNsfw && !defaults.showControversial && !defaults.showWarContent && !defaults.automaticallyRunGifs)
    }

    @Test
    fun everyKeyIsReadIntoItsOwnProperty() {

        val flipped = decode(readFixture("account_settings_every_flag_flipped.json")).values
        for (flag in AccountFlag.entries) {
            assertEquals(!defaults.get(flag), flipped.get(flag), "${flag.wire} is read into ${flag.name}")
        }
        assertEquals(AccountTheme.Light, flipped.theme)
        assertEquals(DefaultSort.Top7d, flipped.defaultSort)
        assertEquals(DefaultPostType.Article, flipped.defaultPostType)
        val rebuilt = AccountFlag.entries.fold(defaults) { acc, flag -> acc.with(flag, !defaults.get(flag)) }
            .copy(theme = AccountTheme.Light, defaultSort = DefaultSort.Top7d, defaultPostType = DefaultPostType.Article, enableQuests = false)
        assertEquals(rebuilt, flipped)
    }

    @Test
    fun theFlagsCoverTheContentAndNotificationSettingsAndHaveDistinctWireNames() {
        assertEquals(22, AccountFlag.entries.size)
        assertEquals(AccountFlag.entries.size, AccountFlag.entries.map { it.wire }.toSet().size)
        assertEquals(8, AccountFlag.entries.count { it.group == AccountFlagGroup.Content })
        assertEquals(14, AccountFlag.entries.count { it.group == AccountFlagGroup.Notifications })
        assertTrue(AccountFlag.entries.all { it.wire == it.wire.lowercase() && ' ' !in it.wire })
    }

    @Test
    fun getAndWithAgreeForEveryFlagAndTouchNothingElse() {
        for (flag in AccountFlag.entries) {
            val on = defaults.with(flag, true)
            val off = defaults.with(flag, false)
            assertTrue(on.get(flag), "${flag.name} on")
            assertTrue(!off.get(flag), "${flag.name} off")
            for (other in AccountFlag.entries - flag) {
                assertEquals(defaults.get(other), on.get(other), "setting ${flag.name} must not move ${other.name}")
            }
            assertEquals(defaults, if (defaults.get(flag)) on else off, "setting a flag to the value it has is no change")
        }
    }

    @Test
    fun theWireNameOfEveryFlagIsTheKeyTheModelWrites() {

        val encoded = encodingDefaults.encodeToJsonElement(AccountSettings.serializer(), AccountSettings()).jsonObject
        for (flag in AccountFlag.entries) {
            val value = encoded[flag.wire]?.jsonPrimitive
            assertEquals(AccountSettings().get(flag), value?.boolean, "${flag.wire} is a boolean key of the model")
        }
    }

    @Test
    fun aMissingKeyIsItsSchemaDefaultAndANullToo() {
        assertEquals(AccountSettings(), decode("{}").values)
        assertEquals(AccountSettings(), decode("""{"show_nsfw":null,"default_sort":null,"theme":null,"blur_nsfw":null}""").values)
        assertEquals(true, decode("""{"show_nsfw":true}""").showNsfw)
        assertEquals(false, decode("""{"blur_nsfw":false}""").blurNsfw)
    }

    @Test
    fun theKeysTheServerReallySentAreKnownAndADefaultIsNotOne() {

        val partial = decode("""{"show_nsfw":false,"show_war_content":true,"show_controversial":null,"theme":"dark","default_sort":"top-7d"}""")
        assertEquals(setOf("show_nsfw", "show_war_content", "theme", "default_sort"), partial.sentKeys)
        assertTrue(partial.sent("show_nsfw") && partial.sent("show_war_content") && partial.sent("default_sort"))
        assertTrue(!partial.sent("show_controversial"), "null is not an answer")
        assertTrue(!partial.sent("default_post_type") && !partial.sent("blur_nsfw"))
        assertEquals(emptySet(), decode("{}").sentKeys)
        assertEquals(emptySet(), decode("[]").sentKeys)
        val everyFlag = decode(readFixture("account_settings_every_flag_flipped.json"))
        assertTrue(AccountFlag.entries.all { everyFlag.sent(it.wire) }, "the full answer holds every flag key")
    }

    @Test
    fun settingsMadeInCodeHaveEveryKeyAndAChangedFlagBecomesSent() {
        assertTrue(AccountSettings().sent("show_nsfw") && AccountSettings().sent("default_sort"))
        val unknown = decode("{}")
        assertTrue(!unknown.sent(AccountFlag.ShowNsfw.wire))
        val after = unknown.with(AccountFlag.ShowNsfw, true)
        assertTrue(after.sent(AccountFlag.ShowNsfw.wire) && after.showNsfw, "the person wrote it")
        assertTrue(!after.sent(AccountFlag.ShowWarContent.wire))
        assertTrue(after.copy(defaultSort = DefaultSort.New).sent(AccountFlag.ShowNsfw.wire), "copy keeps what is known")
    }

    @Test
    fun theTwoSettingsOfBacklog59HaveTheSpecsDefaultsAndAnOlderServerLeavesThemOut() {

        assertTrue(AccountSettings().showNotificationsBox && AccountSettings().subscribeWeeklyWrapped)
        assertTrue(defaults.showNotificationsBox && defaults.subscribeWeeklyWrapped, "the hand-built defaults fixture holds both")
        val older = decode("""{"show_nsfw":true,"subscribe_newsletter":true}""")
        assertTrue(older.showNotificationsBox && older.subscribeWeeklyWrapped, "a body without them reads as the defaults")
        assertTrue(!older.sent("show_notifications_box") && !older.sent("subscribe_weekly_wrapped"), "and they are not an answer of the server")
        val off = decode("""{"show_notifications_box":false,"subscribe_weekly_wrapped":false}""")
        assertTrue(!off.showNotificationsBox && !off.subscribeWeeklyWrapped)
        assertEquals("show_notifications_box", AccountFlag.ShowNotificationsBox.wire)
        assertEquals("subscribe_weekly_wrapped", AccountFlag.SubscribeWeeklyWrapped.wire)
        assertTrue(!older.with(AccountFlag.SubscribeWeeklyWrapped, false).subscribeWeeklyWrapped)
    }

    @Test
    fun anEmptyPhpArrayIsAnEmptySettingsObject() {

        assertEquals(AccountSettings(), decode("[]").values)
        assertEquals(AccountSettings(), decode("  []  ").values)
    }

    @Test
    fun unknownKeysAreIgnoredAndNothingElseIsKept() {
        assertEquals(AccountSettings(), decode("""{"a_new_setting":{"x":1},"another":[1,2],"default_community":"x"}""").values)
    }

    @Test
    fun anUnknownDefaultSortDecodesToUnknownAndDoesNotFail() {
        for (text in listOf("\"hot-99\"", "\"\"", "\"surprise\"", "5", "true", "[]", "{}")) {
            val settings = decode("""{"default_sort":$text,"show_nsfw":true}""")
            assertEquals(DefaultSort.Unknown, settings.defaultSort, "default_sort=$text")
            assertTrue(settings.showNsfw, "the rest of the object survives default_sort=$text")
        }
    }

    @Test
    fun anUnknownDefaultPostTypeDecodesToUnknownAndDoesNotFail() {
        for (text in listOf("\"video\"", "\"\"", "7", "false", "[]")) {
            val settings = decode("""{"default_post_type":$text,"blur_nsfw":false}""")
            assertEquals(DefaultPostType.Unknown, settings.defaultPostType, "default_post_type=$text")
            assertTrue(!settings.blurNsfw)
        }
    }

    @Test
    fun anUnknownThemeDecodesToUnknownAndDoesNotFail() {
        for (text in listOf("\"sepia\"", "\"system\"", "\"\"", "0", "[]")) {
            val settings = decode("""{"theme":$text,"show_war_content":true}""")
            assertEquals(AccountTheme.Unknown, settings.theme, "theme=$text")
            assertTrue(settings.showWarContent)
        }
    }

    @Test
    fun theSortsAreReadFromBothSpellingsTheSnapshotUses() {

        val rows = mapOf(
            "hot-3h" to DefaultSort.Hot3h, "hot-3" to DefaultSort.Hot3h,
            "hot-6h" to DefaultSort.Hot6h, "hot-6" to DefaultSort.Hot6h,
            "hot-12h" to DefaultSort.Hot12h, "hot-12" to DefaultSort.Hot12h,
            "hot-24h" to DefaultSort.Hot24h, "hot-24" to DefaultSort.Hot24h,
            "top-1d" to DefaultSort.Top1d, "top-day" to DefaultSort.Top1d,
            "top-7d" to DefaultSort.Top7d, "top-week" to DefaultSort.Top7d,
            "top-30d" to DefaultSort.Top30d, "top-month" to DefaultSort.Top30d,
            "new" to DefaultSort.New,
            "homepage" to DefaultSort.Homepage,
            "followed" to DefaultSort.Followed,
            "rand" to DefaultSort.Random,
            "favorited" to DefaultSort.Favorited,
            " HOT-24H " to DefaultSort.Hot24h,
        )
        for ((wire, expected) in rows) assertEquals(expected, DefaultSort.fromWire(wire), wire)
        assertEquals(DefaultSort.Unknown, DefaultSort.fromWire(null))
        assertEquals(DefaultSort.Unknown, DefaultSort.fromWire("unknown"), "the placeholder is not a wire value")
    }

    @Test
    fun everyKnownSortHasADistinctWireNameThatReadsBackAsItself() {
        val known = DefaultSort.entries - DefaultSort.Unknown
        assertEquals(12, known.size, "the 12 values of the PATCH schema's enum")
        assertEquals(known.size, known.map { it.wire }.toSet().size)
        for (sort in known) assertEquals(sort, DefaultSort.fromWire(sort.wire), sort.name)
        assertEquals(
            setOf("hot-3h", "hot-6h", "hot-12h", "hot-24h", "top-1d", "top-7d", "top-30d", "new", "homepage", "followed", "rand", "favorited"),
            known.map { it.wire }.toSet(),
        )
    }

    @Test
    fun postTypesAndThemesReadBackFromTheirWireNames() {
        val types = DefaultPostType.entries - DefaultPostType.Unknown
        assertEquals(setOf("all", "article", "discussion"), types.map { it.wire }.toSet())
        for (type in types) assertEquals(type, DefaultPostType.fromWire(type.wire))
        assertEquals(DefaultPostType.Article, DefaultPostType.fromWire(" Article"))
        assertEquals(DefaultPostType.Unknown, DefaultPostType.fromWire(null))
        assertEquals(AccountTheme.Light, AccountTheme.fromWire("LIGHT"))
        assertEquals(AccountTheme.Dark, AccountTheme.fromWire("dark"))
        assertEquals(AccountTheme.Unknown, AccountTheme.fromWire(null))
    }

    @Test
    fun aValueOfTheWrongTypeForAFlagIsADecodingFailureNotAGuess() {

        val failure = runCatching { decode("""{"show_nsfw":"maybe"}""") }.exceptionOrNull()
        assertTrue(failure is SerializationException, "got $failure")
    }

    @Test
    fun aRootThatIsNotAnObjectOrAnEmptyArrayIsNotSettings() {
        for (text in listOf("""[{"show_nsfw":true}]""", "5", "\"x\"")) {
            val failure = runCatching { decode(text) }.exceptionOrNull()
            assertTrue(failure is SerializationException, "root $text: $failure")
        }
    }
}
