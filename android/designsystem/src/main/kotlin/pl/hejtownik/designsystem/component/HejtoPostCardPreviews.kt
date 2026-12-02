package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.designsystem.theme.CardDensity
import pl.hejtownik.designsystem.theme.HejtoLook
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
private fun CardPreview(posts: List<PostCardUi>, look: HejtoLook = HejtoLook.Default) {
    HejtownikTheme(dynamicColor = false, look = look) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.screenMargin), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.cardGap)) {
                for (post in posts) {
                    HejtoPostCard(
                        post = post,
                        onClick = {},
                        onLikeToggle = {},
                        onTagClick = {},
                        onLinkClick = {},
                        onShare = {},
                        onFavoriteToggle = {},
                        onFollowToggle = {},
                    )
                }
            }
        }
    }
}

@Preview(name = "Czcionka 1.3", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun DiscussionCardPreview() = CardPreview(listOf(samplePosts[0], sampleCardPosts[0], sampleCardPosts[1]))

@Preview(name = "Czcionka 1.3", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun ArticleCardPreview() = CardPreview(listOf(sampleKindPosts[0]))

@Preview(name = "Czcionka 1.3", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun LinkCardPreview() = CardPreview(listOf(sampleKindPosts[1]))

@Preview(name = "Czcionka 1.3", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun OfferCardPreview() = CardPreview(listOf(sampleKindPosts[2]))

@Preview(name = "Czcionka 1.3", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun MaskedCardPreview() = CardPreview(listOf(sampleMaskedPost))

@Preview(name = "Czcionka 1.3", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun VideoCardPreview() = CardPreview(listOf(sampleCardPosts[2]))

@Preview(name = "Zwarta, bez liczników i rang", fontScale = 1.3f)
@PreviewLightDark
@Composable
private fun CompactNoCountersCardPreview() = CardPreview(
    posts = listOf(sampleCardPosts[0]),
    look = HejtoLook(density = CardDensity.Compact, showCounters = false, showRankBadges = false),
)
