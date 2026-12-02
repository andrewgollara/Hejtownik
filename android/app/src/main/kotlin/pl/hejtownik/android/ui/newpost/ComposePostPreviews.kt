package pl.hejtownik.android.ui.newpost

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import pl.hejtownik.android.community.CommunityPick
import pl.hejtownik.android.interact.FailureReason
import pl.hejtownik.android.newpost.AttachedImage
import pl.hejtownik.android.newpost.AttachmentStatus
import pl.hejtownik.android.newpost.ComposeField
import pl.hejtownik.android.newpost.ComposePostUiState
import pl.hejtownik.android.newpost.FieldProblem
import pl.hejtownik.android.newpost.Phase
import pl.hejtownik.android.newpost.PostKind
import pl.hejtownik.android.newpost.PublishError
import pl.hejtownik.android.newpost.UploadFailure
import pl.hejtownik.designsystem.theme.HejtownikTheme

@Composable
private fun Screen(state: ComposePostUiState) {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            ComposePostContent(
                state = state,
                pickedImageLoader = null,
                onKindChange = {},
                onOpenCommunityPicker = {},
                onForgetCommunity = {},
                onTitleChange = {},
                onLinkChange = {},
                onTextChange = {},
                onNsfwChange = {},
                onPickImages = {},
                onRemoveImage = {},
                onPublish = {},
                onClose = {},
                onDiscard = {},
                onKeepEditing = {},
            )
        }
    }
}

private val sampleText = "Cześć! Pierwszy raz piszę na Hejto z aplikacji na telefon.\n\n" +
    "**Co o niej sądzicie?** #hejtownik #android"

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ComposePostEmptyPreview() = Screen(ComposePostUiState())

@PreviewLightDark
@PreviewFontScale
@Composable
private fun ComposePostFilledPreview() = Screen(
    ComposePostUiState(
        text = sampleText,
        nsfw = true,
        images = listOf(
            AttachedImage(1, "content://sample/1"),
            AttachedImage(2, "content://sample/2", AttachmentStatus.Uploading),
            AttachedImage(3, "content://sample/3", AttachmentStatus.Uploaded("uuid-3")),
            AttachedImage(4, "content://sample/4", AttachmentStatus.Failed(UploadFailure.Server)),
        ),
    ),
)

@PreviewLightDark
@Composable
private fun ComposePostPublishingPreview() = Screen(
    ComposePostUiState(
        text = sampleText,
        phase = Phase.Publishing,
        images = listOf(AttachedImage(1, "content://sample/1", AttachmentStatus.Uploading)),
    ),
)

@PreviewLightDark
@Composable
private fun ComposePostRejectedPreview() = Screen(
    ComposePostUiState(text = "Hej", error = PublishError.Rejected("Treść wpisu jest za krótka.")),
)

@PreviewLightDark
@Composable
private fun ComposePostNetworkErrorPreview() = Screen(
    ComposePostUiState(text = sampleText, error = PublishError.Failed(FailureReason.Network)),
)

@PreviewLightDark
@Composable
private fun ComposePostCommunityMissingPreview() = Screen(
    ComposePostUiState(text = sampleText, fieldProblems = mapOf(ComposeField.Community to FieldProblem.Required)),
)

@PreviewLightDark
@Composable
private fun ComposePostCommunityDroppedPreview() = Screen(
    ComposePostUiState(kind = PostKind.Link, droppedCommunity = CommunityPick("okazje", "Okazje"), text = "Opis"),
)

@PreviewLightDark
@Composable
private fun ComposePostCommunityNotFoundPreview() = Screen(
    ComposePostUiState(
        text = sampleText,
        community = CommunityPick("stara", "Stara społeczność"),
        fieldProblems = mapOf(ComposeField.Community to FieldProblem.CommunityNotFound),
        offerToForgetCommunity = true,
    ),
)

@PreviewLightDark
@Composable
private fun ComposePostLinkPreview() = Screen(
    ComposePostUiState(
        kind = PostKind.Link,
        community = CommunityPick("technologia", "Technologia"),
        title = "Nowy Kotlin",
        link = "https://kotlinlang.org/",
        text = "Krótki opis znaleziska.",
        fieldProblems = mapOf(ComposeField.Link to FieldProblem.InvalidUrl, ComposeField.Title to FieldProblem.Server("Tytuł już istnieje.")),
    ),
)

@PreviewLightDark
@Composable
private fun ComposePostDiscardPreview() = Screen(ComposePostUiState(text = sampleText, confirmingDiscard = true))

@PreviewLightDark
@Composable
private fun ComposePostTooLongPreview() = Screen(ComposePostUiState(text = "a".repeat(10_050)))
