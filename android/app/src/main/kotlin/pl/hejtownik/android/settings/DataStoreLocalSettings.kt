package pl.hejtownik.android.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.IOException
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import pl.hejtownik.android.community.decodePick
import pl.hejtownik.android.community.decodePicks
import pl.hejtownik.android.community.encode
import pl.hejtownik.android.community.encodePicks
import pl.hejtownik.android.memorial.decodeMemorialTexts
import pl.hejtownik.android.memorial.encodeMemorialTexts
import pl.hejtownik.core.livewatch.LiveCadence
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.repo.CommunitySort
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.HejtoLook
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.theme.HejtoPalette
import java.io.File

internal fun settingsDataStore(scope: CoroutineScope, file: () -> File): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
        produceFile = file,
    )

class DataStoreLocalSettings private constructor(
    private val dataStore: DataStore<Preferences>,
    scope: CoroutineScope,
    initial: LocalSettings,
) : LocalSettingsStore {

    private val state = MutableStateFlow(initial)
    override val settings: StateFlow<LocalSettings> = state.asStateFlow()

    @Volatile
    internal var failedSaves: Int = 0
        private set

    private val unsaved = Channel<LocalSettings>(Channel.CONFLATED)

    init {
        scope.launch {
            for (settings in unsaved) {
                try {
                    dataStore.edit { it.write(settings) }
                } catch (e: IOException) {

                    failedSaves++
                }
            }
        }
    }

    override fun update(transform: (LocalSettings) -> LocalSettings) {
        unsaved.trySend(state.updateAndGet(transform))
    }

    companion object {
        private val Theme = stringPreferencesKey("theme")



        private val DynamicColor = booleanPreferencesKey("wallpaper_colors")
        private val PreviewsFromOtherSites = booleanPreferencesKey("previews_from_other_sites")
        private val EmbedPolicyKey = stringPreferencesKey("embed_policy")
        private val AnimatedAvatarsKey = booleanPreferencesKey("animated_avatars")
        private val AnimatedImagesKey = stringPreferencesKey("animated_images")
        private val ThrobberKey = stringPreferencesKey("throbber")

        private val LegacySheepThrobbersKey = booleanPreferencesKey("sheep_throbbers")
        private val HomeView = stringPreferencesKey("home_view")
        private val FontSize = stringPreferencesKey("font_size")
        private val InterfaceSize = stringPreferencesKey("interface_size")
        private val Palette = stringPreferencesKey("palette")
        private val CardDensityKey = stringPreferencesKey("card_density")
        private val CornerStyleKey = stringPreferencesKey("corner_style")
        private val AvatarShapeKey = stringPreferencesKey("avatar_shape")
        private val ShowCounters = booleanPreferencesKey("show_counters")
        private val ShowRankBadges = booleanPreferencesKey("show_rank_badges")
        private val AmoledKey = booleanPreferencesKey("amoled_black")
        private val NaturalFeedImages = booleanPreferencesKey("natural_feed_images")
        private val CompactBars = booleanPreferencesKey("compact_bars")
        private val MirrorBottomBar = booleanPreferencesKey("mirror_bottom_bar")
        private val DoubleTapLike = booleanPreferencesKey("double_tap_like")
        private val BannerSourceKey = stringPreferencesKey("banner_source")
        private val DefaultCommunityKey = stringPreferencesKey("default_community")
        private val RecentCommunitiesKey = stringPreferencesKey("recent_communities")
        private val CommunitySortKey = stringPreferencesKey("community_sort")


        private val EliteUnlockedKey = booleanPreferencesKey("elite_unlocked")
        private val QuestRemindersKey = booleanPreferencesKey("elite_quest_reminders")
        private val MemorialTextsKey = stringPreferencesKey("memorial_texts")


        private val CommandCenterProfileKey = stringPreferencesKey("command_center_profile")
        private val CommandCenterStaffBreakdownKey = booleanPreferencesKey("command_center_staff_breakdown")
        private val CommandCenterDayCapKey = intPreferencesKey("command_center_day_cap")
        private val CommandCenterWidgetOrderKey = stringPreferencesKey("command_center_widget_order")
        private val CommandCenterHiddenWidgetsKey = stringPreferencesKey("command_center_hidden_widgets")
        private val HejtoTinderKey = booleanPreferencesKey("hejto_tinder_words")
        private val OldHejtoTinderKey = booleanPreferencesKey("hejto_tinder")


        private val MsgEnabled = booleanPreferencesKey("msg_enabled")
        private val MsgReplies = booleanPreferencesKey("msg_replies")
        private val MsgOnlyFollowed = booleanPreferencesKey("msg_only_followed")
        private val MsgQuietEnabled = booleanPreferencesKey("msg_quiet_enabled")
        private val MsgQuietFrom = intPreferencesKey("msg_quiet_from")
        private val MsgQuietTo = intPreferencesKey("msg_quiet_to")
        private val MsgInterval = stringPreferencesKey("msg_interval")
        private val MsgTextMode = stringPreferencesKey("msg_text_mode")
        private val MsgBubbles = booleanPreferencesKey("msg_bubbles")

        fun open(
            context: Context,
            scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ): DataStoreLocalSettings {
            val appContext = context.applicationContext
            return open(settingsDataStore(scope) { appContext.preferencesDataStoreFile("hejtownik_settings") }, scope)
        }

        fun open(dataStore: DataStore<Preferences>, scope: CoroutineScope): DataStoreLocalSettings {
            val initial = try {
                runBlocking { dataStore.data.first().read() }
            } catch (e: IOException) {
                LocalSettings()
            }
            return DataStoreLocalSettings(dataStore, scope, initial)
        }

        private fun Preferences.read(): LocalSettings {
            val defaults = LocalSettings()
            return LocalSettings(
                theme = ThemeChoice.fromStored(this[Theme]),

                amoled = this[AmoledKey] ?: (this[Theme] == "amoled"),
                dynamicColor = this[DynamicColor] ?: defaults.dynamicColor,
                previewsFromOtherSites = this[PreviewsFromOtherSites] ?: defaults.previewsFromOtherSites,
                embedPolicy = EmbedPolicy.fromStored(this[EmbedPolicyKey]),
                animatedAvatars = this[AnimatedAvatarsKey] ?: defaults.animatedAvatars,
                animatedImages = AnimatedImages.fromStored(this[AnimatedImagesKey]),
                throbber = ThrobberStyle.fromStored(this[ThrobberKey], legacySheep = this[LegacySheepThrobbersKey]),
                homeView = HomeChoice.fromStored(this[HomeView]),
                fontSize = FontSizeChoice.fromStored(this[FontSize]),
                interfaceSize = InterfaceSizeChoice.fromStored(this[InterfaceSize]),
                look = HejtoLook(
                    palette = HejtoPalette.fromStored(this[Palette]),
                    density = CardDensity.fromStored(this[CardDensityKey]),
                    corners = CornerStyle.fromStored(this[CornerStyleKey]),
                    avatarShape = AvatarShape.fromStored(this[AvatarShapeKey]),
                    showCounters = this[ShowCounters] ?: defaults.look.showCounters,
                    showRankBadges = this[ShowRankBadges] ?: defaults.look.showRankBadges,
                    naturalFeedImages = this[NaturalFeedImages] ?: defaults.look.naturalFeedImages,
                    compactBars = this[CompactBars] ?: defaults.look.compactBars,
                    mirrorBottomBar = this[MirrorBottomBar] ?: defaults.look.mirrorBottomBar,
                    doubleTapLike = this[DoubleTapLike] ?: defaults.look.doubleTapLike,
                ),
                bannerSource = BannerSource.fromStored(this[BannerSourceKey]),
                defaultCommunity = decodePick(this[DefaultCommunityKey]),
                recentCommunities = decodePicks(this[RecentCommunitiesKey]),
                messaging = readMessaging(),
                communitySort = CommunitySort.entries.firstOrNull { it.name == this[CommunitySortKey] } ?: defaults.communitySort,
                elite = EliteSettings(
                    unlocked = this[EliteUnlockedKey] ?: false,
                    memorialTexts = decodeMemorialTexts(this[MemorialTextsKey]),
                    questReminders = this[QuestRemindersKey] ?: false,
                ),
                hejtoTinder = this[HejtoTinderKey] ?: defaults.hejtoTinder,
                commandCenter = CommandCenterSettings(
                    profile = LiveProfile.entries.firstOrNull { it.name == this[CommandCenterProfileKey] } ?: defaults.commandCenter.profile,
                    staffBreakdown = this[CommandCenterStaffBreakdownKey] ?: defaults.commandCenter.staffBreakdown,
                    dayCap = this[CommandCenterDayCapKey]?.takeIf { it in LiveCadence.MIN_DAY_CAP..LiveCadence.MAX_DAY_CAP },
                    widgetOrder = this[CommandCenterWidgetOrderKey].orEmpty().split(',').filter { it.isNotEmpty() },
                    hiddenWidgets = this[CommandCenterHiddenWidgetsKey].orEmpty().split(',').filter { it.isNotEmpty() }.toSet(),
                ),
            )
        }

        private fun Preferences.readMessaging(): MessagingSettings {
            val defaults = MessagingSettings()
            return MessagingSettings(
                messagingEnabledByUser = this[MsgEnabled] ?: defaults.messagingEnabledByUser,
                repliesEnabled = this[MsgReplies] ?: defaults.repliesEnabled,
                onlyFromFollowed = this[MsgOnlyFollowed] ?: defaults.onlyFromFollowed,
                quietHours = QuietHoursSetting(
                    enabled = this[MsgQuietEnabled] ?: defaults.quietHours.enabled,
                    fromMinute = QuietHoursSetting.minuteOrDefault(this[MsgQuietFrom], defaults.quietHours.fromMinute),
                    toMinute = QuietHoursSetting.minuteOrDefault(this[MsgQuietTo], defaults.quietHours.toMinute),
                ),
                pollInterval = PollInterval.fromStored(this[MsgInterval]),
                textMode = MessageTextMode.fromStored(this[MsgTextMode]),
                bubblesEnabled = this[MsgBubbles] ?: defaults.bubblesEnabled,
            )
        }

        private fun MutablePreferences.write(settings: LocalSettings) {
            this[Theme] = settings.theme.stored
            this[AmoledKey] = settings.amoled
            this[DynamicColor] = settings.dynamicColor
            this[PreviewsFromOtherSites] = settings.previewsFromOtherSites
            this[EmbedPolicyKey] = settings.embedPolicy.stored
            this[AnimatedAvatarsKey] = settings.animatedAvatars
            this[AnimatedImagesKey] = settings.animatedImages.stored
            this[ThrobberKey] = settings.throbber.stored
            remove(LegacySheepThrobbersKey)
            this[HomeView] = settings.homeView.stored
            this[FontSize] = settings.fontSize.stored
            this[InterfaceSize] = settings.interfaceSize.stored
            this[Palette] = settings.look.palette.stored
            this[CardDensityKey] = settings.look.density.stored
            this[CornerStyleKey] = settings.look.corners.stored
            this[AvatarShapeKey] = settings.look.avatarShape.stored
            this[ShowCounters] = settings.look.showCounters
            this[ShowRankBadges] = settings.look.showRankBadges
            this[NaturalFeedImages] = settings.look.naturalFeedImages
            this[CompactBars] = settings.look.compactBars
            this[MirrorBottomBar] = settings.look.mirrorBottomBar
            this[DoubleTapLike] = settings.look.doubleTapLike
            this[BannerSourceKey] = settings.bannerSource.stored
            val defaultCommunity = settings.defaultCommunity
            if (defaultCommunity == null) remove(DefaultCommunityKey) else this[DefaultCommunityKey] = defaultCommunity.encode()
            this[RecentCommunitiesKey] = settings.recentCommunities.encodePicks()
            this[CommunitySortKey] = settings.communitySort.name
            this[EliteUnlockedKey] = settings.elite.unlocked
            this[QuestRemindersKey] = settings.elite.questReminders
            this[HejtoTinderKey] = settings.hejtoTinder
            this[CommandCenterProfileKey] = settings.commandCenter.profile.name
            this[CommandCenterStaffBreakdownKey] = settings.commandCenter.staffBreakdown
            val dayCap = settings.commandCenter.dayCap
            if (dayCap == null) remove(CommandCenterDayCapKey) else this[CommandCenterDayCapKey] = dayCap
            this[CommandCenterWidgetOrderKey] = settings.commandCenter.widgetOrder.joinToString(",")
            this[CommandCenterHiddenWidgetsKey] = settings.commandCenter.hiddenWidgets.sorted().joinToString(",")
            remove(OldHejtoTinderKey)
            val memorialTexts = settings.elite.memorialTexts
            if (memorialTexts == null) remove(MemorialTextsKey) else this[MemorialTextsKey] = encodeMemorialTexts(memorialTexts)
            val messaging = settings.messaging
            this[MsgEnabled] = messaging.messagingEnabledByUser
            this[MsgReplies] = messaging.repliesEnabled
            this[MsgOnlyFollowed] = messaging.onlyFromFollowed
            this[MsgQuietEnabled] = messaging.quietHours.enabled
            this[MsgQuietFrom] = messaging.quietHours.fromMinute
            this[MsgQuietTo] = messaging.quietHours.toMinute
            this[MsgInterval] = messaging.pollInterval.stored
            this[MsgTextMode] = messaging.textMode.stored
            this[MsgBubbles] = messaging.bubblesEnabled
        }
    }
}
