package pl.hejtownik.android.ui.profileimages

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.R
import pl.hejtownik.android.profileimages.FitMode
import pl.hejtownik.android.profileimages.FittedImage
import pl.hejtownik.android.profileimages.ProfileImageFailure
import pl.hejtownik.android.profileimages.ProfileImageKind
import pl.hejtownik.android.profileimages.ProfileImageProblem
import pl.hejtownik.android.profileimages.ProfileImageStage
import pl.hejtownik.android.profileimages.ProfileImagesState
import pl.hejtownik.android.profileimages.ProfileImagesViewModel
import pl.hejtownik.android.ui.ShellSnackbarHost
import pl.hejtownik.designsystem.component.HejtoDetailTopBar
import pl.hejtownik.designsystem.component.HejtoProgressButton
import pl.hejtownik.designsystem.component.HejtoSegmentedControl
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.MinTouchTarget

@Composable
fun ProfileImagesScreen(
    onBack: () -> Unit,
    onRequireLogin: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileImagesViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.pick(uri.toString())
    }
    ProfileImagesContent(
        state = state,
        onSelectKind = viewModel::selectKind,
        onSelectMode = viewModel::selectMode,
        onPick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onSave = { viewModel.confirm(onRequireLogin) },
        onDiscard = viewModel::discard,
        onDismissProblem = viewModel::dismissProblem,
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun ProfileImagesContent(
    state: ProfileImagesState,
    onSelectKind: (ProfileImageKind) -> Unit,
    onSelectMode: (FitMode) -> Unit,
    onPick: () -> Unit,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismissProblem: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val kinds = ProfileImageKind.entries
    val modes = FitMode.entries
    Scaffold(
        modifier = modifier,
        topBar = { HejtoDetailTopBar(title = stringResource(R.string.profile_images_title), onBack = onBack) },
        snackbarHost = { ShellSnackbarHost() },
    ) { inner ->
        Column(
            modifier = Modifier.padding(inner).verticalScroll(rememberScrollState()).padding(HejtoSpacing.screenMargin),
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m),
        ) {
            HejtoSegmentedControl(
                options = kinds.map { stringResource(it.labelRes()) },
                selectedIndex = kinds.indexOf(state.kind),
                onSelect = { onSelectKind(kinds[it]) },
                groupLabel = stringResource(R.string.profile_images_kind_group),
                minHeight = MinTouchTarget,
            )
            Text(
                text = stringResource(state.kind.sizeRes(), state.kind.targetWidth.toString(), state.kind.targetHeight.toString()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PreviewBox(state)
            HejtoSegmentedControl(
                options = modes.map { stringResource(it.labelRes()) },
                selectedIndex = modes.indexOf(state.mode),
                onSelect = { onSelectMode(modes[it]) },
                groupLabel = stringResource(R.string.profile_images_mode_group),
                minHeight = MinTouchTarget,
            )
            state.problem?.let { ProblemLine(it, onDismissProblem) }
            if (state.stage == ProfileImageStage.Saved) {
                Text(
                    text = stringResource(R.string.profile_images_saved),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            OutlinedButton(onClick = onPick, enabled = !state.busy, modifier = Modifier.fillMaxWidth().heightIn(min = MinTouchTarget)) {
                Text(stringResource(if (state.preview == null) R.string.profile_images_pick else R.string.profile_images_pick_another))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(HejtoSpacing.m), verticalAlignment = Alignment.CenterVertically) {
                HejtoProgressButton(
                    text = stringResource(R.string.profile_images_save),
                    onClick = onSave,
                    loading = state.stage == ProfileImageStage.Uploading,
                    enabled = state.canConfirm,
                    loadingDescription = stringResource(R.string.profile_images_saving),
                )
                TextButton(
                    onClick = onDiscard,
                    enabled = state.preview != null && state.stage != ProfileImageStage.Uploading,
                    modifier = Modifier.heightIn(min = MinTouchTarget),
                ) {
                    Text(stringResource(R.string.profile_images_discard))
                }
            }
            Text(
                text = stringResource(R.string.profile_images_privacy),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PreviewBox(state: ProfileImagesState) {
    val kind = state.kind
    val shape = RoundedCornerShape(if (kind == ProfileImageKind.Avatar) 24.dp else 12.dp)
    val widthFraction = if (kind == ProfileImageKind.Avatar) 0.6f else 1f
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .aspectRatio(kind.targetWidth.toFloat() / kind.targetHeight)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val preview = state.preview
        val bitmap = remember(preview) { preview?.toImageBitmap() }
        when {
            bitmap != null -> Image(
                bitmap = bitmap,
                contentDescription = stringResource(R.string.profile_images_preview_description),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth(),
            )
            state.stage == ProfileImageStage.Reading -> Text(
                text = stringResource(R.string.profile_images_reading),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(HejtoSpacing.m),
            )
            else -> Text(
                text = stringResource(R.string.profile_images_empty),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(HejtoSpacing.m),
            )
        }
    }
}

@Composable
private fun ProblemLine(problem: ProfileImageProblem, onDismiss: () -> Unit) {
    val dismiss = stringResource(R.string.profile_images_problem_dismiss)
    Row(
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Assertive },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = problem.message(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = MinTouchTarget)) {
            Text(dismiss)
        }
    }
}

@Composable
private fun ProfileImageProblem.message(): String {
    val text = detail?.takeIf { it.isNotBlank() }
    return when (failure) {
        ProfileImageFailure.UnsupportedType -> stringResource(R.string.profile_images_problem_unsupported)
        ProfileImageFailure.Unreadable -> stringResource(R.string.profile_images_problem_unreadable)
        ProfileImageFailure.TooLarge -> stringResource(R.string.profile_images_problem_too_large)
        ProfileImageFailure.Network -> stringResource(R.string.profile_images_problem_network)
        ProfileImageFailure.Server ->
            if (text != null) stringResource(R.string.profile_images_problem_server_detail, text) else stringResource(R.string.profile_images_problem_server)
        ProfileImageFailure.Rejected ->
            if (text != null) stringResource(R.string.profile_images_problem_rejected_detail, text) else stringResource(R.string.profile_images_problem_rejected)
        ProfileImageFailure.RateLimited -> stringResource(R.string.profile_images_problem_rate_limited)
        ProfileImageFailure.Unconfirmed -> stringResource(R.string.profile_images_problem_unconfirmed)
        ProfileImageFailure.SessionExpired -> stringResource(R.string.profile_images_problem_session)
    }
}

private fun FittedImage.toImageBitmap() = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()

private fun ProfileImageKind.labelRes(): Int = when (this) {
    ProfileImageKind.Avatar -> R.string.profile_images_kind_avatar
    ProfileImageKind.Banner -> R.string.profile_images_kind_banner
    ProfileImageKind.Userbar -> R.string.profile_images_kind_userbar
}

private fun ProfileImageKind.sizeRes(): Int = when (this) {
    ProfileImageKind.Avatar -> R.string.profile_images_size_avatar
    ProfileImageKind.Banner -> R.string.profile_images_size_banner
    ProfileImageKind.Userbar -> R.string.profile_images_size_userbar
}

private fun FitMode.labelRes(): Int = when (this) {
    FitMode.Crop -> R.string.profile_images_mode_crop
    FitMode.Whole -> R.string.profile_images_mode_whole
}
