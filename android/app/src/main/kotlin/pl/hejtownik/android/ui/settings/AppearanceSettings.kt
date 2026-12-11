package pl.hejtownik.android.ui.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.R
import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.android.settings.AnimatedImages
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.android.settings.FontSizeChoice
import pl.hejtownik.android.settings.InterfaceSizeChoice
import pl.hejtownik.android.settings.LocalSettings
import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.android.settings.isDefaultAppearance
import pl.hejtownik.android.ui.DrawerHeader
import pl.hejtownik.android.ui.drawerHeaderState
import pl.hejtownik.designsystem.component.HejtoPostCard
import pl.hejtownik.designsystem.component.HejtoSettingsControlRow
import pl.hejtownik.designsystem.component.HejtoSettingsNote
import pl.hejtownik.designsystem.component.HejtoSettingsSubheading
import pl.hejtownik.designsystem.component.HejtoStepSlider
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.component.HejtoSwatchChoice
import pl.hejtownik.designsystem.component.HejtoSwatchPicker
import pl.hejtownik.designsystem.component.HejtoSwitchRow
import pl.hejtownik.designsystem.component.LocalSettingsQuery
import pl.hejtownik.designsystem.component.PostCardUi
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.DynamicColorSupported
import pl.hejtownik.designsystem.theme.HejtoPalette
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget
import pl.hejtownik.designsystem.theme.swatch

internal fun appearanceGroup(scope: SettingsGroupScope) = SettingsGroup(
    id = SettingsGroupIds.Appearance,
    titleRes = R.string.settings_section_appearance,
    pinnedPreview = { AppearancePreview(scope.state.local) },
    content = { AppearanceRows(scope.state.local, scope.state.viewer, scope.actions) },
)

@Composable
internal fun ColumnScope.AppearanceRows(local: LocalSettings, viewer: ViewerAccount?, actions: SettingsActions) {
    HejtoSettingsSubheading(stringResource(R.string.settings_appearance_colors))
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_theme_label),
        icon = HejtoIcons.DarkMode,
        supportingText = stringResource(R.string.settings_theme_hint),
        keywords = stringResource(R.string.settings_theme_keywords),
    ) {
        SegmentedSetting(
            choices = ThemeChoice.entries,
            selected = local.theme,
            labels = ThemeChoice.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onTheme,
            groupLabel = stringResource(R.string.settings_theme_label),
        )
    }
    HejtoSwitchRow(
        label = stringResource(R.string.settings_theme_amoled_switch),
        infoNote = stringResource(R.string.settings_theme_amoled_note),
        checked = local.amoled,
        onCheckedChange = actions.onAmoled,
        icon = HejtoIcons.DarkMode,
        keywords = stringResource(R.string.settings_theme_amoled_keywords),
    )

    if (DynamicColorSupported) {
        HejtoSwitchRow(
            label = stringResource(R.string.settings_dynamic_color),
            supportingText = stringResource(R.string.settings_dynamic_color_hint),
            checked = local.dynamicColor,
            onCheckedChange = actions.onDynamicColor,
            icon = HejtoIcons.Image,
        )
    }
    PaletteRow(local, actions)

    HejtoSettingsSubheading(stringResource(R.string.settings_appearance_size))
    FontSizeRow(local.fontSize, local.interfaceSize, actions)
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_interface_size_label),
        icon = HejtoIcons.ZoomIn,
        supportingText = stringResource(R.string.settings_interface_size_hint),
    ) {
        SegmentedSetting(
            choices = InterfaceSizeChoice.entries,
            selected = local.interfaceSize,
            labels = InterfaceSizeChoice.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onInterfaceSize,
            groupLabel = stringResource(R.string.settings_interface_size_label),
        )
    }

    HejtoSettingsSubheading(stringResource(R.string.settings_appearance_cards))
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_card_density_label),
        icon = HejtoIcons.Density,
        supportingText = stringResource(R.string.settings_card_density_hint),
    ) {
        SegmentedSetting(
            choices = CardDensity.entries,
            selected = local.look.density,
            labels = CardDensity.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onCardDensity,
            groupLabel = stringResource(R.string.settings_card_density_label),
        )
    }
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_corner_style_label),
        icon = HejtoIcons.Corners,
        supportingText = stringResource(R.string.settings_corner_style_hint),
    ) {
        SegmentedSetting(
            choices = CornerStyle.entries,
            selected = local.look.corners,
            labels = CornerStyle.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onCornerStyle,
            groupLabel = stringResource(R.string.settings_corner_style_label),
        )
    }
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_avatar_shape_label),
        icon = HejtoIcons.Person,
        supportingText = stringResource(R.string.settings_avatar_shape_hint),
    ) {
        SegmentedSetting(
            choices = AvatarShape.entries,
            selected = local.look.avatarShape,
            labels = AvatarShape.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onAvatarShape,
            groupLabel = stringResource(R.string.settings_avatar_shape_label),
        )
    }
    HejtoSwitchRow(
        label = stringResource(R.string.settings_animated_avatars),
        infoNote = stringResource(R.string.settings_animated_avatars_note),
        checked = local.animatedAvatars,
        onCheckedChange = actions.onAnimatedAvatars,
        icon = HejtoIcons.Person,
        keywords = stringResource(R.string.settings_animated_avatars_keywords),
    )
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_animated_images_label),
        icon = HejtoIcons.Image,
        supportingText = stringResource(R.string.settings_animated_images_hint),
        infoNote = stringResource(R.string.settings_animated_images_note),
        keywords = stringResource(R.string.settings_animated_images_keywords),
    ) {
        SegmentedSetting(
            choices = AnimatedImages.entries,
            selected = local.animatedImages,
            labels = AnimatedImages.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onAnimatedImages,
            groupLabel = stringResource(R.string.settings_animated_images_label),
        )
    }
    ThrobberRow(local, actions)
    HejtoSwitchRow(
        label = stringResource(R.string.settings_show_counters),
        infoNote = stringResource(R.string.settings_show_counters_note),
        checked = local.look.showCounters,
        onCheckedChange = actions.onShowCounters,
        icon = HejtoIcons.BoltOutline,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_show_rank_badges),
        supportingText = stringResource(R.string.settings_show_rank_badges_hint),
        infoNote = stringResource(R.string.settings_show_rank_badges_note),
        checked = local.look.showRankBadges,
        onCheckedChange = actions.onShowRankBadges,
        icon = HejtoIcons.Star,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_natural_feed_images),
        infoNote = stringResource(R.string.settings_natural_feed_images_note),
        checked = local.look.naturalFeedImages,
        onCheckedChange = actions.onNaturalFeedImages,
        icon = HejtoIcons.Image,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_compact_bars),
        infoNote = stringResource(R.string.settings_compact_bars_note),
        checked = local.look.compactBars,
        onCheckedChange = actions.onCompactBars,
        icon = HejtoIcons.Density,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_mirror_bottom_bar),
        infoNote = stringResource(R.string.settings_mirror_bottom_bar_note),
        checked = local.look.mirrorBottomBar,
        onCheckedChange = actions.onMirrorBottomBar,
        icon = HejtoIcons.Menu,
    )
    HejtoSwitchRow(
        label = stringResource(R.string.settings_double_tap_like),
        infoNote = stringResource(R.string.settings_double_tap_like_note),
        checked = local.look.doubleTapLike,
        onCheckedChange = actions.onDoubleTapLike,
        icon = HejtoIcons.Bolt,
    )
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_banner_source_label),
        icon = HejtoIcons.Image,
        infoNote = stringResource(R.string.settings_banner_source_note),
    ) {
        SegmentedSetting(
            choices = BannerSource.entries,
            selected = local.bannerSource,
            labels = BannerSource.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onBannerSource,
            groupLabel = stringResource(R.string.settings_banner_source_label),
        )
        BannerPreview(local, viewer)
    }

    if (LocalSettingsQuery.current == null) {
        OutlinedButton(
            onClick = actions.onResetAppearance,
            enabled = !local.isDefaultAppearance(),
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.heightIn(min = MinTouchTarget).padding(top = HejtoSpacing.s),
        ) {
            Icon(HejtoIcons.Restart, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.settings_look_reset))
        }
    }
    HejtoSettingsNote(stringResource(R.string.settings_look_reset_note))
}

@Composable
private fun PaletteRow(local: LocalSettings, actions: SettingsActions) {
    val dark = local.theme.isDark(systemDark = isSystemInDarkTheme())

    val wallpaperInForce = local.dynamicColor && DynamicColorSupported
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_palette_label),
        icon = HejtoIcons.Palette,
        supportingText = stringResource(if (wallpaperInForce) R.string.settings_palette_wallpaper_active else R.string.settings_palette_hint),
        infoNote = if (wallpaperInForce) stringResource(R.string.settings_palette_wallpaper_active_note) else null,
    ) {
        HejtoSwatchPicker(
            choices = HejtoPalette.entries.map { palette ->
                val swatch = palette.swatch(dark)
                HejtoSwatchChoice(palette, stringResource(palette.labelRes), swatch.accent, swatch.container)
            },
            selected = if (wallpaperInForce) null else local.look.palette,
            onSelect = actions.onPalette,
        )
    }
}

@Composable
private fun FontSizeRow(fontSize: FontSizeChoice, interfaceSize: InterfaceSizeChoice, actions: SettingsActions) {
    val followsPhone = fontSize == FontSizeChoice.System

    val phoneTextScale = LocalDensity.current.fontScale * interfaceSize.scale
    val shown = if (followsPhone) FontSizeChoice.nearestTo(phoneTextScale) else fontSize
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_font_size_label),
        icon = HejtoIcons.TextSize,
        infoNote = stringResource(R.string.settings_font_size_note),
    ) {
        HejtoSwitchRow(
            label = stringResource(R.string.settings_font_size_system),
            checked = followsPhone,
            onCheckedChange = { follow -> actions.onFontSize(if (follow) FontSizeChoice.System else FontSizeChoice.nearestTo(phoneTextScale)) },
        )
        HejtoStepSlider(
            labels = FontSizeChoice.SliderSteps.map { stringResource(it.labelRes) },
            selectedIndex = shown.sliderIndex ?: 0,
            onSelect = { actions.onFontSize(FontSizeChoice.fromSliderIndex(it)) },
            enabled = !followsPhone,
            groupLabel = stringResource(R.string.settings_font_size_label),
            disabledStateDescription = stringResource(R.string.settings_font_size_system),
        )
    }
}

@Composable
internal fun AppearancePreview(local: LocalSettings, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.settings_look_preview_title)
    val sample = PostCardUi(
        title = stringResource(R.string.settings_look_preview_post_title),
        excerptMarkdown = stringResource(R.string.settings_look_preview_post_text),
        authorName = stringResource(R.string.settings_look_preview_author),
        authorAvatarUrl = null,
        communityName = null,
        timeLabel = stringResource(R.string.settings_look_preview_time),
        tags = emptyList(),
        likeCount = 12,
        liked = true,
        commentCount = 3,
    )
    Column(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = label }) {
        HejtoPostCard(post = sample, onClick = {}, onLikeToggle = {}, onTagClick = {}, onLinkClick = {})
    }
}

@Composable
private fun BannerPreview(local: LocalSettings, viewer: ViewerAccount?) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clearAndSetSemantics { },
    ) {
        DrawerHeader(state = drawerHeaderState(viewer, local.bannerSource))
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun AppearanceRowsPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l)) {
                AppearanceRows(local = LocalSettings(fontSize = FontSizeChoice.Large), viewer = null, actions = SettingsActions())
            }
        }
    }
}

@Composable
internal fun ThrobberRow(local: LocalSettings, actions: SettingsActions) {
    HejtoSettingsControlRow(
        title = stringResource(R.string.settings_throbber_label),
        icon = HejtoIcons.Star,
        supportingText = stringResource(R.string.settings_throbber_hint),
        infoNote = stringResource(R.string.settings_throbber_note),
        keywords = stringResource(R.string.settings_throbber_keywords),
    ) {
        SegmentedSetting(
            choices = ThrobberStyle.entries,
            selected = local.throbber,
            labels = ThrobberStyle.entries.map { stringResource(it.labelRes) },
            onSelect = actions.onThrobber,
            groupLabel = stringResource(R.string.settings_throbber_label),
        )
    }
}
