package pl.hejtownik.android.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import pl.hejtownik.android.R
import pl.hejtownik.android.settings.BannerSource
import pl.hejtownik.android.settings.FontSizeChoice
import pl.hejtownik.android.settings.HomeChoice
import pl.hejtownik.android.settings.InterfaceSizeChoice
import pl.hejtownik.android.settings.ThemeChoice
import pl.hejtownik.core.model.AccountFlag
import pl.hejtownik.core.model.AccountSettings
import pl.hejtownik.core.model.DefaultPostType
import pl.hejtownik.core.model.DefaultSort
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.android.settings.AnimatedImages
import pl.hejtownik.designsystem.component.ThrobberStyle
import pl.hejtownik.designsystem.theme.AvatarShape
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.CornerStyle
import pl.hejtownik.designsystem.theme.HejtoPalette

internal val AccountFlag.labelRes: Int
    @StringRes get() = when (this) {
        AccountFlag.ShowNsfw -> R.string.settings_flag_show_nsfw
        AccountFlag.BlurNsfw -> R.string.settings_flag_blur_nsfw
        AccountFlag.ShowControversial -> R.string.settings_flag_show_controversial
        AccountFlag.ShowWarContent -> R.string.settings_flag_show_war_content
        AccountFlag.CensorSwearWords -> R.string.settings_flag_censor_swear_words
        AccountFlag.ShowRanksInComments -> R.string.settings_flag_show_ranks_in_comments
        AccountFlag.AutomaticallyRunGifs -> R.string.settings_flag_automatically_run_gifs
        AccountFlag.ShowSimilarPosts -> R.string.settings_flag_show_similar_posts
        AccountFlag.ShowNotificationsBox -> R.string.settings_flag_show_notifications_box
        AccountFlag.SubscribeWeeklyWrapped -> R.string.settings_flag_subscribe_weekly_wrapped
        AccountFlag.SubscribeUserMention -> R.string.settings_flag_subscribe_user_mention
        AccountFlag.SubscribePostComment -> R.string.settings_flag_subscribe_post_comment
        AccountFlag.SubscribePostLike -> R.string.settings_flag_subscribe_post_like
        AccountFlag.SubscribeCommentLike -> R.string.settings_flag_subscribe_comment_like
        AccountFlag.SubscribeNewFollower -> R.string.settings_flag_subscribe_new_follower
        AccountFlag.SubscribeReflinkUsed -> R.string.settings_flag_subscribe_reflink_used
        AccountFlag.SubscribeFollowedUserPost -> R.string.settings_flag_subscribe_followed_user_post
        AccountFlag.SubscribeFollowedTagPost -> R.string.settings_flag_subscribe_followed_tag_post
        AccountFlag.SubscribeFollowedCommunityPost -> R.string.settings_flag_subscribe_followed_community_post
        AccountFlag.EmailUnreadNotifications -> R.string.settings_flag_email_unread_notifications
        AccountFlag.EmailUnreadConversations -> R.string.settings_flag_email_unread_conversations
        AccountFlag.Newsletter -> R.string.settings_flag_newsletter
    }

internal val AccountFlag.hintRes: Int?
    @StringRes get() = when (this) {
        AccountFlag.ShowRanksInComments -> R.string.settings_flag_show_ranks_in_comments_hint
        AccountFlag.AutomaticallyRunGifs -> R.string.settings_flag_automatically_run_gifs_hint
        AccountFlag.SubscribeUserMention -> R.string.settings_flag_subscribe_user_mention_hint
        AccountFlag.ShowNsfw, AccountFlag.BlurNsfw, AccountFlag.ShowControversial, AccountFlag.ShowWarContent, AccountFlag.CensorSwearWords,
        AccountFlag.ShowSimilarPosts, AccountFlag.ShowNotificationsBox, AccountFlag.SubscribeWeeklyWrapped, AccountFlag.SubscribeReflinkUsed,
        AccountFlag.SubscribePostComment, AccountFlag.SubscribePostLike, AccountFlag.SubscribeCommentLike, AccountFlag.SubscribeNewFollower,
        AccountFlag.SubscribeFollowedUserPost, AccountFlag.SubscribeFollowedTagPost, AccountFlag.SubscribeFollowedCommunityPost,
        AccountFlag.EmailUnreadNotifications, AccountFlag.EmailUnreadConversations, AccountFlag.Newsletter,
        -> null
    }

internal val AccountFlag.noteRes: Int?
    @StringRes get() = when (this) {
        AccountFlag.ShowNsfw -> R.string.settings_flag_show_nsfw_note
        AccountFlag.BlurNsfw -> R.string.settings_flag_blur_nsfw_note
        AccountFlag.ShowControversial -> R.string.settings_flag_show_controversial_note
        AccountFlag.ShowWarContent -> R.string.settings_flag_show_war_content_note
        AccountFlag.CensorSwearWords -> R.string.settings_flag_censor_swear_words_note
        AccountFlag.ShowSimilarPosts -> R.string.settings_flag_show_similar_posts_note
        AccountFlag.ShowNotificationsBox -> R.string.settings_flag_show_notifications_box_note
        AccountFlag.SubscribeWeeklyWrapped -> R.string.settings_flag_subscribe_weekly_wrapped_note
        AccountFlag.SubscribeReflinkUsed -> R.string.settings_flag_subscribe_reflink_used_note
        AccountFlag.ShowRanksInComments, AccountFlag.AutomaticallyRunGifs, AccountFlag.SubscribeUserMention,
        AccountFlag.SubscribePostComment, AccountFlag.SubscribePostLike, AccountFlag.SubscribeCommentLike, AccountFlag.SubscribeNewFollower,
        AccountFlag.SubscribeFollowedUserPost, AccountFlag.SubscribeFollowedTagPost, AccountFlag.SubscribeFollowedCommunityPost,
        AccountFlag.EmailUnreadNotifications, AccountFlag.EmailUnreadConversations, AccountFlag.Newsletter,
        -> null
    }

internal val AccountFlag.icon: ImageVector
    @Composable get() = when (this) {
        AccountFlag.ShowNsfw -> HejtoIcons.Visibility
        AccountFlag.BlurNsfw -> HejtoIcons.VisibilityOff
        AccountFlag.ShowControversial -> HejtoIcons.Flame
        AccountFlag.ShowWarContent -> HejtoIcons.Error
        AccountFlag.CensorSwearWords -> HejtoIcons.VisibilityOff
        AccountFlag.ShowRanksInComments -> HejtoIcons.Star
        AccountFlag.AutomaticallyRunGifs -> HejtoIcons.Play
        AccountFlag.ShowSimilarPosts -> HejtoIcons.Article
        AccountFlag.ShowNotificationsBox -> HejtoIcons.Notifications
        AccountFlag.SubscribeWeeklyWrapped -> HejtoIcons.Mail
        AccountFlag.SubscribeUserMention -> HejtoIcons.AlternateEmail
        AccountFlag.SubscribePostComment -> HejtoIcons.Comment
        AccountFlag.SubscribePostLike, AccountFlag.SubscribeCommentLike -> HejtoIcons.Bolt
        AccountFlag.SubscribeNewFollower -> HejtoIcons.PersonAdd
        AccountFlag.SubscribeReflinkUsed -> HejtoIcons.Link
        AccountFlag.SubscribeFollowedUserPost -> HejtoIcons.Person
        AccountFlag.SubscribeFollowedTagPost -> HejtoIcons.Tag
        AccountFlag.SubscribeFollowedCommunityPost -> HejtoIcons.People
        AccountFlag.EmailUnreadNotifications, AccountFlag.EmailUnreadConversations, AccountFlag.Newsletter -> HejtoIcons.Mail
    }

internal val DefaultSort.labelRes: Int?
    @StringRes get() = when (this) {
        DefaultSort.Hot3h -> R.string.settings_sort_hot_3h
        DefaultSort.Hot6h -> R.string.settings_sort_hot_6h
        DefaultSort.Hot12h -> R.string.settings_sort_hot_12h
        DefaultSort.Hot24h -> R.string.settings_sort_hot_24h
        DefaultSort.Top1d -> R.string.settings_sort_top_1d
        DefaultSort.Top7d -> R.string.settings_sort_top_7d
        DefaultSort.Top30d -> R.string.settings_sort_top_30d
        DefaultSort.New -> R.string.settings_sort_new
        DefaultSort.Homepage -> R.string.settings_sort_homepage
        DefaultSort.Followed -> R.string.settings_sort_followed
        DefaultSort.Random -> R.string.settings_sort_random
        DefaultSort.Favorited -> R.string.settings_sort_favorited
        DefaultSort.Unknown -> null
    }

internal val DefaultPostType.labelRes: Int?
    @StringRes get() = when (this) {
        DefaultPostType.All -> R.string.settings_post_type_all
        DefaultPostType.Article -> R.string.settings_post_type_article
        DefaultPostType.Discussion -> R.string.settings_post_type_discussion
        DefaultPostType.Unknown -> null
    }

internal val ThemeChoice.labelRes: Int
    @StringRes get() = when (this) {
        ThemeChoice.System -> R.string.settings_theme_system
        ThemeChoice.Light -> R.string.settings_theme_light
        ThemeChoice.Dark -> R.string.settings_theme_dark
    }

internal val HomeChoice.labelRes: Int
    @StringRes get() = when (this) {
        HomeChoice.Account -> R.string.settings_home_view_account
        HomeChoice.Homepage -> R.string.feed_view_homepage
        HomeChoice.Hot -> R.string.feed_view_hot
        HomeChoice.Top -> R.string.feed_view_top
        HomeChoice.Commented -> R.string.feed_view_commented
        HomeChoice.New -> R.string.feed_view_new
        HomeChoice.Followed -> R.string.feed_view_followed
        HomeChoice.Saved -> R.string.feed_view_saved
        HomeChoice.Random -> R.string.feed_view_random
        HomeChoice.Links -> R.string.feed_type_link
    }

internal val FontSizeChoice.labelRes: Int
    @StringRes get() = when (this) {
        FontSizeChoice.System -> R.string.settings_font_size_system
        FontSizeChoice.Small -> R.string.settings_font_size_small
        FontSizeChoice.Normal -> R.string.settings_font_size_normal
        FontSizeChoice.Large -> R.string.settings_font_size_large
        FontSizeChoice.ExtraLarge -> R.string.settings_font_size_extra_large
    }

internal val InterfaceSizeChoice.labelRes: Int
    @StringRes get() = when (this) {
        InterfaceSizeChoice.Compact -> R.string.settings_interface_size_compact
        InterfaceSizeChoice.Normal -> R.string.settings_interface_size_normal
        InterfaceSizeChoice.Comfortable -> R.string.settings_interface_size_comfortable
    }

internal val HejtoPalette.labelRes: Int
    @StringRes get() = when (this) {
        HejtoPalette.Hejto -> R.string.settings_palette_hejto
        HejtoPalette.Amber -> R.string.settings_palette_amber
        HejtoPalette.Forest -> R.string.settings_palette_forest
        HejtoPalette.Sea -> R.string.settings_palette_sea
        HejtoPalette.Violet -> R.string.settings_palette_violet
        HejtoPalette.Graphite -> R.string.settings_palette_graphite
    }

internal val CardDensity.labelRes: Int
    @StringRes get() = when (this) {
        CardDensity.Compact -> R.string.settings_card_density_compact
        CardDensity.Comfortable -> R.string.settings_card_density_comfortable
    }

internal val CornerStyle.labelRes: Int
    @StringRes get() = when (this) {
        CornerStyle.Sharper -> R.string.settings_corner_style_sharper
        CornerStyle.Standard -> R.string.settings_corner_style_standard
        CornerStyle.Rounder -> R.string.settings_corner_style_rounder
    }

internal val AvatarShape.labelRes: Int
    @StringRes get() = when (this) {
        AvatarShape.Circle -> R.string.settings_avatar_shape_circle
        AvatarShape.Squircle -> R.string.settings_avatar_shape_squircle
    }

internal val AnimatedImages.labelRes: Int
    @StringRes get() = when (this) {
        AnimatedImages.Always -> R.string.settings_animated_images_always
        AnimatedImages.WifiOnly -> R.string.settings_animated_images_wifi
        AnimatedImages.Never -> R.string.settings_animated_images_never
    }

internal val ThrobberStyle.labelRes: Int
    @StringRes get() = when (this) {
        ThrobberStyle.Standard -> R.string.settings_throbber_standard
        ThrobberStyle.Sheep -> R.string.settings_throbber_sheep
        ThrobberStyle.Astronaut -> R.string.settings_throbber_astronaut
    }

internal val BannerSource.labelRes: Int
    @StringRes get() = when (this) {
        BannerSource.Own -> R.string.settings_banner_source_own
        BannerSource.Default -> R.string.settings_banner_source_default
        BannerSource.None -> R.string.settings_banner_source_none
    }

internal val SortChoices: List<DefaultSort> = DefaultSort.entries.filter { it != DefaultSort.Unknown }

internal val PostTypeChoices: List<DefaultPostType> = DefaultPostType.entries.filter { it != DefaultPostType.Unknown }

internal val ContentFlags: List<AccountFlag> = listOf(
    AccountFlag.ShowNsfw,
    AccountFlag.BlurNsfw,
    AccountFlag.ShowControversial,
    AccountFlag.ShowWarContent,
    AccountFlag.ShowRanksInComments,
    AccountFlag.ShowSimilarPosts,
)

internal val FlagsNotOnScreen: Set<AccountFlag> = setOf(AccountFlag.CensorSwearWords, AccountFlag.AutomaticallyRunGifs)

internal fun AccountFlag.isAvailable(settings: AccountSettings): Boolean =
    this != AccountFlag.SubscribeWeeklyWrapped || settings.subscribeNewsletter

internal val AccountNotificationFlags: List<AccountFlag> = listOf(
    AccountFlag.ShowNotificationsBox,
    AccountFlag.SubscribeUserMention,
    AccountFlag.SubscribePostComment,
    AccountFlag.SubscribePostLike,
    AccountFlag.SubscribeCommentLike,
    AccountFlag.SubscribeNewFollower,
    AccountFlag.SubscribeReflinkUsed,
    AccountFlag.SubscribeFollowedUserPost,
    AccountFlag.SubscribeFollowedTagPost,
    AccountFlag.SubscribeFollowedCommunityPost,
)

internal val EmailFlags: List<AccountFlag> = listOf(
    AccountFlag.EmailUnreadNotifications,
    AccountFlag.EmailUnreadConversations,
    AccountFlag.Newsletter,
    AccountFlag.SubscribeWeeklyWrapped,
)
