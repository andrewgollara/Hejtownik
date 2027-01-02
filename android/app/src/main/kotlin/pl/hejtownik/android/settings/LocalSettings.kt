package pl.hejtownik.android.settings

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.community.withRecent
import pl.hejtownik.android.memorial.MemorialTexts
import pl.hejtownik.core.livewatch.LiveProfile
import pl.hejtownik.core.repo.CommunitySort
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.theme.HejtoLook

enum class ThemeChoice(val stored: String) {
    System("system"),
    Light("light"),
    Dark("dark"),
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        System -> systemDark
        Light -> false
        Dark -> true
    }

    companion object {
        fun fromStored(value: String?): ThemeChoice = if (value == "amoled") Dark else entries.firstOrNull { it.stored == value } ?: System
    }
}

data class LocalSettings(
    val theme: ThemeChoice = ThemeChoice.System,
    val dynamicColor: Boolean = false,
    val previewsFromOtherSites: Boolean = false,
    val embedPolicy: EmbedPolicy = EmbedPolicy.Ask,
    val homeView: HomeChoice = HomeChoice.Account,
    val fontSize: FontSizeChoice = FontSizeChoice.System,
    val interfaceSize: InterfaceSizeChoice = InterfaceSizeChoice.Normal,
    val animatedAvatars: Boolean = true,
    val animatedImages: AnimatedImages = AnimatedImages.Always,
    val throbber: ThrobberStyle = ThrobberStyle.Sheep,
    val look: HejtoLook = HejtoLook.Default,
    val bannerSource: BannerSource = BannerSource.Own,
    val defaultCommunity: CommunityPick? = null,
    val recentCommunities: List<CommunityPick> = emptyList(),
    val messaging: MessagingSettings = MessagingSettings(),
    val amoled: Boolean = false,
    val communitySort: CommunitySort = CommunitySort.MostPosts,
    val elite: EliteSettings = EliteSettings(),
    val hejtoTinder: Boolean = false,
    val commandCenter: CommandCenterSettings = CommandCenterSettings(),
) {
    fun communityToPreselect(): CommunityPick? = defaultCommunity ?: recentCommunities.firstOrNull()

    fun pinnedCommunities(): List<CommunityPick> =
        listOfNotNull(defaultCommunity) + recentCommunities.filter { it.slug != defaultCommunity?.slug }

    fun afterPostingIn(pick: CommunityPick): LocalSettings = copy(recentCommunities = recentCommunities.withRecent(pick))
}

data class CommandCenterSettings(
    val profile: LiveProfile = LiveProfile.Zwykly,
    val staffBreakdown: Boolean = false,
    val dayCap: Int? = null,
    val widgetOrder: List<String> = emptyList(),
    val hiddenWidgets: Set<String> = emptySet(),
)

data class EliteSettings(
    val unlocked: Boolean = false,
    val memorialTexts: List<String>? = null,
    val questReminders: Boolean = false,
) {
    val questRemindersActive: Boolean get() = unlocked && questReminders

    val texts: List<String> get() = memorialTexts ?: MemorialTexts.Defaults
}

interface LocalSettingsStore {
    val settings: StateFlow<LocalSettings>

    fun update(transform: (LocalSettings) -> LocalSettings)
}

class MemoryLocalSettings(initial: LocalSettings = LocalSettings()) : LocalSettingsStore {
    private val state = MutableStateFlow(initial)
    override val settings: StateFlow<LocalSettings> = state.asStateFlow()
    override fun update(transform: (LocalSettings) -> LocalSettings) = state.update(transform)
}
