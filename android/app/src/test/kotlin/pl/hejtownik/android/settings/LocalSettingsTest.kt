package pl.hejtownik.android.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.core.repo.CommunitySort
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.HejtoLook
import pl.hejtownik.designsystem.theme.HejtoPalette
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalSettingsTest {

    @Test
    fun theDefaultsFollowThePhoneUseTheHejtoPaletteAndKeepPreviewsToTrustedSites() {
        val defaults = LocalSettings()
        assertEquals(ThemeChoice.System, defaults.theme)
        assertFalse(defaults.dynamicColor, "the Hejto palette is the default; the wallpaper colours are an option")
        assertFalse(defaults.previewsFromOtherSites, "privacy by default: previews from other sites are off until the person turns them on")
    }

    @Test
    fun aStoredThemeIsReadBackAndAnythingElseIsTheSystemTheme() {
        for (choice in ThemeChoice.entries) assertEquals(choice, ThemeChoice.fromStored(choice.stored), choice.name)
        for (stored in listOf(null, "", "sepia", "DARK", " dark", "2", "black")) assertEquals(ThemeChoice.System, ThemeChoice.fromStored(stored), "stored=$stored")
        assertEquals(listOf("system", "light", "dark"), ThemeChoice.entries.map { it.stored }, "these words are on disk: renaming one loses the choice")
    }

    @Test
    fun theThemeChoiceDecidesDarknessAndOnlyTheSystemOneAsksThePhone() {

        val table = listOf(
            Triple(ThemeChoice.System, false, false),
            Triple(ThemeChoice.System, true, true),
            Triple(ThemeChoice.Light, false, false),
            Triple(ThemeChoice.Light, true, false),
            Triple(ThemeChoice.Dark, false, true),
            Triple(ThemeChoice.Dark, true, true),
        )
        for ((choice, systemDark, expected) in table) assertEquals(expected, choice.isDark(systemDark), "$choice, phone dark=$systemDark")
    }



    private val dir = createTempDirectory("hejtownik-settings").toFile()
    private val scopes = mutableListOf<CoroutineScope>()

    @AfterTest
    fun cleanUp() {
        scopes.forEach { it.cancel() }
        dir.deleteRecursively()
    }

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }

    private fun file() = File(dir, "settings.preferences_pb")

    private class Opened(val store: DataStoreLocalSettings, val scope: CoroutineScope, val dataStore: DataStore<Preferences>) {
        fun close() = runBlocking { scope.coroutineContext[Job]!!.cancelAndJoin() }
    }

    private fun open(): Opened {
        val scope = newScope()
        val dataStore = settingsDataStore(scope) { file() }
        return Opened(DataStoreLocalSettings.open(dataStore, scope), scope, dataStore)
    }

    private class InMemoryPreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private fun openOver(dataStore: DataStore<Preferences>): Opened {
        val scope = newScope()
        return Opened(DataStoreLocalSettings.open(dataStore, scope), scope, dataStore)
    }

    @Test
    fun nothingStoredGivesTheDefaults() {
        assertEquals(LocalSettings(), open().store.settings.value)
    }

    @Test
    fun aChangeShowsAtOnceAndIsThereAgainAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(theme = ThemeChoice.Dark, dynamicColor = true, previewsFromOtherSites = true) }
        assertEquals(LocalSettings(ThemeChoice.Dark, dynamicColor = true, previewsFromOtherSites = true), first.store.settings.value, "in memory in the same breath")

        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("theme")] == "dark" && it[booleanPreferencesKey("previews_from_other_sites")] == true } }
        assertEquals(0, first.store.failedSaves)
        first.close()

        assertEquals(LocalSettings(ThemeChoice.Dark, dynamicColor = true, previewsFromOtherSites = true), openOver(disk).store.settings.value)
    }

    @Test
    fun theCommandCenterLayoutAndDayCapSurviveARestartAndABadStoredValueIsDropped() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(commandCenter = it.commandCenter.copy(dayCap = 1_000, widgetOrder = listOf("Trends", "Pulse"), hiddenWidgets = setOf("HotSpots"))) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("command_center_hidden_widgets")] == "HotSpots" } }
        first.close()

        val back = openOver(disk).store.settings.value.commandCenter
        assertEquals(1_000, back.dayCap)
        assertEquals(listOf("Trends", "Pulse"), back.widgetOrder)
        assertEquals(setOf("HotSpots"), back.hiddenWidgets)

        val wrong = InMemoryPreferences()
        wrong.updateData { it.toMutablePreferences().also { p -> p[androidx.datastore.preferences.core.intPreferencesKey("command_center_day_cap")] = 7 } }
        assertEquals(null, openOver(wrong).store.settings.value.commandCenter.dayCap, "a cap outside the allowed range is not applied")
    }

    @Test
    fun aBurstOfChangesEndsWithTheLastOneInMemoryAndAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        for (choice in listOf(ThemeChoice.Dark, ThemeChoice.Light, ThemeChoice.Dark, ThemeChoice.Light, ThemeChoice.System)) {
            first.store.update { it.copy(theme = choice) }
        }

        first.store.update { it.copy(theme = ThemeChoice.Light, dynamicColor = true) }
        assertEquals(LocalSettings(ThemeChoice.Light, dynamicColor = true), first.store.settings.value)
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("wallpaper_colors")] == true } }
        assertEquals(0, first.store.failedSaves)
        first.close()
        assertEquals(LocalSettings(ThemeChoice.Light, dynamicColor = true), openOver(disk).store.settings.value)
    }

    @Test
    fun theDefaultAndTheRecentCommunitiesAreThereAgainAtTheNextStartAndTheDefaultCanBeRemoved() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        val hydepark = CommunityPick("hydepark", "Hydepark", listOf("discussion", "link"))
        val memy = CommunityPick("memy", "Memy")
        first.store.update { it.copy(defaultCommunity = hydepark, recentCommunities = listOf(memy, hydepark)) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("default_community")] != null } }
        first.close()

        val second = openOver(disk)
        assertEquals(hydepark, second.store.settings.value.defaultCommunity)
        assertEquals(listOf(memy, hydepark), second.store.settings.value.recentCommunities)

        second.store.update { it.copy(defaultCommunity = null) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("default_community")] == null } }
        second.close()
        val third = openOver(disk).store.settings.value
        assertEquals(null, third.defaultCommunity)
        assertEquals(listOf(memy, hydepark), third.recentCommunities)
    }

    @Test
    fun theCommunitySortIsThereAgainAtTheNextStartAndAnUnknownValueIsTheDefault() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(communitySort = CommunitySort.Name) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("community_sort")] == "Name" } }
        first.close()
        assertEquals(CommunitySort.Name, openOver(disk).store.settings.value.communitySort)

        val damaged = InMemoryPreferences()
        damaged.edit { it[stringPreferencesKey("community_sort")] = "Nonsense" }
        assertEquals(CommunitySort.MostPosts, openOver(damaged).store.settings.value.communitySort)
    }

    @Test
    fun aDamagedCommunityEntryIsIgnoredNotAnError() = runBlocking {
        val disk = InMemoryPreferences()
        disk.edit {
            it[stringPreferencesKey("default_community")] = "nie slug!\tX"
            it[stringPreferencesKey("recent_communities")] = "\t\n??\nsport\tSport\tdiscussion"
        }
        val settings = openOver(disk).store.settings.value
        assertEquals(null, settings.defaultCommunity)
        assertEquals(listOf(CommunityPick("sport", "Sport", listOf("discussion"))), settings.recentCommunities)
    }

    @Test
    fun theBlackBackgroundIsASwitchOfItsOwnAndAnOldAmoledThemeReadsAsDarkWithItOn() = runBlocking {
        assertEquals(false, LocalSettings().amoled)
        val old = InMemoryPreferences()
        old.edit { it[stringPreferencesKey("theme")] = "amoled" }
        val migrated = openOver(old).store.settings.value
        assertEquals(ThemeChoice.Dark, migrated.theme)
        assertEquals(true, migrated.amoled)

        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(theme = ThemeChoice.System, amoled = true) }
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("amoled_black")] == true } }
        first.close()
        val again = openOver(disk).store.settings.value
        assertEquals(ThemeChoice.System, again.theme)
        assertEquals(true, again.amoled)

        val unknown = InMemoryPreferences()
        unknown.edit { it[stringPreferencesKey("theme")] = "midnight" }
        assertEquals(ThemeChoice.System, openOver(unknown).store.settings.value.theme)
        assertEquals(false, openOver(unknown).store.settings.value.amoled)
    }

    @Test
    fun theDisplayAndHomeChoicesDefaultToWhatTheAppDidBefore() {
        val defaults = LocalSettings()
        assertEquals(HomeChoice.Account, defaults.homeView)
        assertEquals(FontSizeChoice.System, defaults.fontSize)
        assertEquals(InterfaceSizeChoice.Normal, defaults.interfaceSize)
    }

    @Test
    fun theHomeViewAndTheTwoSizesAreSavedAndThereAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        val chosen = LocalSettings(homeView = HomeChoice.Hot, fontSize = FontSizeChoice.ExtraLarge, interfaceSize = InterfaceSizeChoice.Comfortable)
        first.store.update { chosen }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("home_view")] == "hot" && it[stringPreferencesKey("interface_size")] == "comfortable" } }
        assertEquals("extra_large", disk.data.first()[stringPreferencesKey("font_size")])
        first.close()
        assertEquals(chosen, openOver(disk).store.settings.value)
    }

    @Test
    fun aStoredSizeOrHomeViewFromALaterVersionIsTheDefault() = runBlocking {
        val disk = InMemoryPreferences()
        disk.edit {
            it[stringPreferencesKey("home_view")] = "kanal"
            it[stringPreferencesKey("font_size")] = "gigantic"
            it[stringPreferencesKey("interface_size")] = "tiny"
        }
        assertEquals(LocalSettings(), openOver(disk).store.settings.value)
    }

    @Test
    fun resettingTheDisplayRestoresBothSizesAndKeepsEverythingElse() {
        val changed = LocalSettings(
            theme = ThemeChoice.Dark,
            homeView = HomeChoice.New,
            fontSize = FontSizeChoice.Large,
            interfaceSize = InterfaceSizeChoice.Compact,
        )
        assertEquals(changed.copy(fontSize = FontSizeChoice.System, interfaceSize = InterfaceSizeChoice.Normal), changed.withDefaultDisplay())
    }

    @Test
    fun theLookAndTheBannerDefaultToTheAppAsItWasBefore() {
        val defaults = LocalSettings()
        assertEquals(HejtoLook.Default, defaults.look)
        assertEquals(BannerSource.Own, defaults.bannerSource)
        assertEquals(listOf("own", "default", "none"), BannerSource.entries.map { it.stored }, "these words are on disk")
        for (source in BannerSource.entries) assertEquals(source, BannerSource.fromStored(source.stored))
        for (stored in listOf(null, "", "mine", "NONE")) assertEquals(BannerSource.Own, BannerSource.fromStored(stored), "stored=$stored")
    }

    @Test
    fun theLookAndTheBannerSourceAreSavedAndThereAtTheNextStart() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        val chosen = LocalSettings(
            look = HejtoLook(HejtoPalette.Forest, CardDensity.Compact, CornerStyle.Rounder, AvatarShape.Squircle, showCounters = false, showRankBadges = false),
            bannerSource = BannerSource.None,
        )
        first.store.update { chosen }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("banner_source")] == "none" } }
        val stored = disk.data.first()
        assertEquals("forest", stored[stringPreferencesKey("palette")])
        assertEquals("compact", stored[stringPreferencesKey("card_density")])
        assertEquals("rounder", stored[stringPreferencesKey("corner_style")])
        assertEquals("squircle", stored[stringPreferencesKey("avatar_shape")])
        assertEquals(false, stored[booleanPreferencesKey("show_counters")])
        assertEquals(false, stored[booleanPreferencesKey("show_rank_badges")])
        first.close()
        assertEquals(chosen, openOver(disk).store.settings.value)
    }

    @Test
    fun theFeedAndBarChoicesDefaultToTheAppAsItWasAndAreSavedAndThereAtTheNextStart() = runBlocking {
        val defaults = LocalSettings().look
        assertEquals(true, defaults.naturalFeedImages)
        assertEquals(false, defaults.compactBars)
        assertEquals(false, defaults.mirrorBottomBar)
        assertEquals(false, defaults.doubleTapLike)
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        val chosen = LocalSettings(look = HejtoLook(naturalFeedImages = false, compactBars = true, mirrorBottomBar = true, doubleTapLike = true))
        first.store.update { chosen }
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("double_tap_like")] == true } }
        val stored = disk.data.first()
        assertEquals(false, stored[booleanPreferencesKey("natural_feed_images")])
        assertEquals(true, stored[booleanPreferencesKey("compact_bars")])
        assertEquals(true, stored[booleanPreferencesKey("mirror_bottom_bar")])
        first.close()
        assertEquals(chosen, openOver(disk).store.settings.value)
    }

    @Test
    fun resettingTheLookAlsoRestoresTheFeedAndBarChoices() {
        val changed = LocalSettings(look = HejtoLook(naturalFeedImages = false, compactBars = true, mirrorBottomBar = true, doubleTapLike = true))
        assertEquals(false, changed.isDefaultAppearance())
        assertEquals(HejtoLook.Default, changed.withDefaultAppearance().look)
    }

    @Test
    fun aStoredLookFromALaterVersionIsTheDefault() = runBlocking {
        val disk = InMemoryPreferences()
        disk.edit {
            it[stringPreferencesKey("palette")] = "neon"
            it[stringPreferencesKey("card_density")] = "airy"
            it[stringPreferencesKey("corner_style")] = "round"
            it[stringPreferencesKey("avatar_shape")] = "star"
            it[stringPreferencesKey("banner_source")] = "gif"
        }
        assertEquals(LocalSettings(), openOver(disk).store.settings.value)
    }

    @Test
    fun resettingTheLookRestoresItsDefaultsTheHejtoPaletteAndTheBannerAndKeepsTheRest() {
        val changed = LocalSettings(
            theme = ThemeChoice.Dark,
            dynamicColor = true,
            homeView = HomeChoice.New,
            fontSize = FontSizeChoice.Large,
            look = HejtoLook(palette = HejtoPalette.Amber, showCounters = false),
            bannerSource = BannerSource.None,
        )
        assertEquals(LocalSettings(theme = ThemeChoice.Dark, homeView = HomeChoice.New, fontSize = FontSizeChoice.Large), changed.withDefaultLook())
    }



    @Test
    fun theAppearanceIsDefaultOnlyWhenTheLookAndBothSizesAre() {
        assertTrue(LocalSettings().isDefaultAppearance())
        assertTrue(LocalSettings(theme = ThemeChoice.Dark, homeView = HomeChoice.New).isDefaultAppearance(), "the theme and the home view are not part of the reset")
        assertFalse(LocalSettings(fontSize = FontSizeChoice.Large).isDefaultAppearance())
        assertFalse(LocalSettings(interfaceSize = InterfaceSizeChoice.Compact).isDefaultAppearance())
        assertFalse(LocalSettings(look = HejtoLook(showCounters = false)).isDefaultAppearance())
        assertFalse(LocalSettings(bannerSource = BannerSource.None).isDefaultAppearance())
        assertFalse(LocalSettings(dynamicColor = true).isDefaultAppearance())
    }

    @Test
    fun resettingTheAppearanceRestoresTheLookAndTheSizesAndKeepsTheThemeAndTheHomeView() {
        val changed = LocalSettings(
            theme = ThemeChoice.Dark,
            dynamicColor = true,
            homeView = HomeChoice.New,
            fontSize = FontSizeChoice.Large,
            interfaceSize = InterfaceSizeChoice.Compact,
            look = HejtoLook(palette = HejtoPalette.Amber, showCounters = false),
            bannerSource = BannerSource.None,
        )
        assertEquals(LocalSettings(theme = ThemeChoice.Dark, homeView = HomeChoice.New), changed.withDefaultAppearance())
        assertTrue(changed.withDefaultAppearance().isDefaultAppearance())
    }



    @Test
    fun theWallpaperColoursAreOffWhenNeverStoredAndTheStoredChoiceIsKeptWhenItWas() = runBlocking {
        val dynamic = booleanPreferencesKey("wallpaper_colors")

        val never = InMemoryPreferences()
        assertFalse(openOver(never).store.settings.value.dynamicColor, "unset: the Hejto palette")
        val otherSettingsOnly = InMemoryPreferences()
        otherSettingsOnly.edit { it[stringPreferencesKey("theme")] = "dark" }
        assertFalse(openOver(otherSettingsOnly).store.settings.value.dynamicColor, "unset next to other stored settings: the Hejto palette")

        val chosenOn = InMemoryPreferences()
        chosenOn.edit { it[dynamic] = true }
        assertTrue(openOver(chosenOn).store.settings.value.dynamicColor, "stored true: kept as the person chose it")

        val chosenOff = InMemoryPreferences()
        chosenOff.edit { it[dynamic] = false }
        assertFalse(openOver(chosenOff).store.settings.value.dynamicColor, "stored false: kept as the person chose it")
    }

    @Test
    fun theEmbedChoiceSurvivesARestartAndAnUnknownWordAsksAgain() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(embedPolicy = EmbedPolicy.Never) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("embed_policy")] == "never" } }
        first.close()
        assertEquals(EmbedPolicy.Never, openOver(disk).store.settings.value.embedPolicy)
        disk.edit { it[stringPreferencesKey("embed_policy")] = "from-the-future" }
        assertEquals(EmbedPolicy.Ask, openOver(disk).store.settings.value.embedPolicy)
    }

    @Test
    fun theEliteOptionsAreLockedAndTheTextsAreTheDefaultsUntilTheyAreChanged() {
        val elite = LocalSettings().elite
        assertFalse(elite.unlocked)
        assertEquals(null, elite.memorialTexts)
        assertEquals(pl.hejtownik.android.memorial.MemorialTexts.Defaults, elite.texts)
    }

    @Test
    fun theEliteUnlockAndTheEditedTextsSurviveARestartAndResettingGoesBackToTheDefaults() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(elite = EliteSettings(unlocked = true, memorialTexts = listOf("jedno", "[*]"))) }
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("elite_unlocked")] == true && it[stringPreferencesKey("memorial_texts")] == "jedno\n[*]" } }
        first.close()
        val second = openOver(disk)
        assertEquals(EliteSettings(unlocked = true, memorialTexts = listOf("jedno", "[*]")), second.store.settings.value.elite)

        second.store.update { it.copy(elite = it.elite.copy(memorialTexts = null)) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("memorial_texts")] == null } }
        second.close()
        assertEquals(EliteSettings(unlocked = true), openOver(disk).store.settings.value.elite, "defaults again, still unlocked")
    }

    @Test
    fun anEmptiedListStaysEmptyAndRelockingKeepsTheTexts() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(elite = EliteSettings(unlocked = false, memorialTexts = emptyList())) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("memorial_texts")] == "" } }
        first.close()
        assertEquals(EliteSettings(unlocked = false, memorialTexts = emptyList()), openOver(disk).store.settings.value.elite)
    }

    @Test
    fun theThrobberIsTheSheepByDefaultAndTheChoiceSurvivesARestart() = runBlocking {
        val disk = InMemoryPreferences()
        assertEquals(ThrobberStyle.Sheep, LocalSettings().throbber)
        assertEquals(ThrobberStyle.Sheep, openOver(disk).store.settings.value.throbber)
        val first = openOver(disk)
        first.store.update { it.copy(throbber = ThrobberStyle.Astronaut) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("throbber")] == "astronaut" } }
        first.close()
        assertEquals(ThrobberStyle.Astronaut, openOver(disk).store.settings.value.throbber)
        disk.edit { it[stringPreferencesKey("throbber")] = "from-the-future" }
        assertEquals(ThrobberStyle.Sheep, openOver(disk).store.settings.value.throbber)
    }

    @Test
    fun theOldSheepSwitchMigratesToTheSheepAndTheNextSaveDropsIt() = runBlocking {
        val disk = InMemoryPreferences()
        disk.edit { it[booleanPreferencesKey("sheep_throbbers")] = true }
        val first = openOver(disk)
        assertEquals(ThrobberStyle.Sheep, first.store.settings.value.throbber)
        first.store.update { it.copy(homeView = HomeChoice.New) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("throbber")] == "sheep" } }
        assertEquals(null, disk.data.first()[booleanPreferencesKey("sheep_throbbers")], "the old key is gone after the save")
        first.close()
        assertEquals(ThrobberStyle.Sheep, openOver(disk).store.settings.value.throbber)
    }

    @Test
    fun anOldSwitchThatWasOffStaysStandardAndANewChoiceBeatsTheOldSwitch() = runBlocking {
        val off = InMemoryPreferences()
        off.edit { it[booleanPreferencesKey("sheep_throbbers")] = false }
        assertEquals(ThrobberStyle.Standard, openOver(off).store.settings.value.throbber)
        val both = InMemoryPreferences()
        both.edit {
            it[booleanPreferencesKey("sheep_throbbers")] = true
            it[stringPreferencesKey("throbber")] = "standard"
        }
        assertEquals(ThrobberStyle.Standard, openOver(both).store.settings.value.throbber)
    }

    @Test
    fun theAnimationChoicesSurviveARestartAndAnUnknownWordMovesEverything() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(animatedAvatars = false, animatedImages = AnimatedImages.WifiOnly) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("animated_images")] == "wifi" } }
        first.close()
        val reopened = openOver(disk).store.settings.value
        assertFalse(reopened.animatedAvatars)
        assertEquals(AnimatedImages.WifiOnly, reopened.animatedImages)
        disk.edit { it[stringPreferencesKey("animated_images")] = "from-the-future" }
        assertEquals(AnimatedImages.Always, openOver(disk).store.settings.value.animatedImages)
    }

    @Test
    fun aFileWrittenByTheOldVersionWithTheOldKeyReadsAsTheHejtoPaletteAndKeepsTheRest() = runBlocking {

        val disk = InMemoryPreferences()
        disk.edit {
            it[booleanPreferencesKey("dynamic_color")] = true
            it[stringPreferencesKey("theme")] = "dark"
            it[booleanPreferencesKey("previews_from_other_sites")] = true
            it[stringPreferencesKey("palette")] = "sea"
        }
        val read = openOver(disk).store.settings.value
        assertFalse(read.dynamicColor, "the old key is ignored: the Hejto palette for every install")
        assertEquals(ThemeChoice.Dark, read.theme)
        assertTrue(read.previewsFromOtherSites)
        assertEquals(HejtoPalette.Sea, read.look.palette, "the palette the person picked is kept (and now shows)")

        val store = openOver(disk)
        store.store.update { it.copy(dynamicColor = true) }
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("wallpaper_colors")] == true } }
        store.close()
        assertTrue(openOver(disk).store.settings.value.dynamicColor)
        val oldOnly = InMemoryPreferences()
        oldOnly.edit { it[booleanPreferencesKey("dynamic_color")] = false }
        assertFalse(openOver(oldOnly).store.settings.value.dynamicColor)
    }

    @Test
    fun aFreshInstallThatSavesSomethingElseKeepsTheHejtoPaletteAndANewChoiceSticks() = runBlocking {
        val disk = InMemoryPreferences()
        val first = openOver(disk)
        first.store.update { it.copy(theme = ThemeChoice.Light) }
        withTimeout(5_000) { disk.data.first { it[stringPreferencesKey("theme")] == "light" } }
        first.close()
        val second = openOver(disk)
        assertFalse(second.store.settings.value.dynamicColor)
        second.store.update { it.copy(dynamicColor = true) }
        withTimeout(5_000) { disk.data.first { it[booleanPreferencesKey("wallpaper_colors")] == true } }
        second.close()
        assertTrue(openOver(disk).store.settings.value.dynamicColor)
    }

    @Test
    fun aDamagedFileIsReplacedAndGivesTheDefaults() {
        file().writeBytes(byteArrayOf(0x7f, 0x00, 0x13, 0x37, 0x42, 0x01, 0x02, 0x03))
        assertEquals(LocalSettings(), open().store.settings.value)
    }
}
