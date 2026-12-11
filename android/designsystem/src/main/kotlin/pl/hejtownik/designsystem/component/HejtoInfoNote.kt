package pl.hejtownik.designsystem.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

const val InfoNoteScrimTag = "info-note-scrim"

const val SettingsCaptionTag = "settings-caption"

const val InfoNoteCardTag = "info-note-card"

private val NoteMaxWidth = 300.dp

@Composable
fun HejtoInfoNote(title: String, note: String, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<Rect?>(null) }
    val description = stringResource(R.string.ds_info_note_label, title)
    val openLabel = stringResource(R.string.ds_info_note_open)
    Box(
        modifier = modifier
            .size(MinTouchTarget)
            .onGloballyPositioned { anchor = it.boundsInWindow() }
            .clip(CircleShape)
            .semantics { contentDescription = description }
            .clickable(onClickLabel = openLabel, role = Role.Button) { open = true },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = HejtoIcons.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }

    val placed = anchor
    if (open && placed != null) InfoNotePopup(note = note, anchor = placed, onDismiss = { open = false })
}

@Composable
private fun InfoNotePopup(note: String, anchor: Rect, onDismiss: () -> Unit) {
    val dismissLabel = stringResource(R.string.ds_info_note_dismiss)
    val density = LocalDensity.current
    val margin = with(density) { HejtoSpacing.l.roundToPx() }
    val gap = with(density) { HejtoSpacing.xs.roundToPx() }
    val maxWidth = with(density) { NoteMaxWidth.roundToPx() }
    val insets = WindowInsets.safeDrawing
    val keepTop = maxOf(margin, insets.getTop(density))
    val keepBottom = maxOf(margin, insets.getBottom(density))
    Popup(
        popupPositionProvider = WindowOriginPositionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = false, clippingEnabled = false),
    ) {
        Layout(
            content = {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.testTag(InfoNoteCardTag),
                ) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(HejtoSpacing.l)
                            .semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag(InfoNoteScrimTag)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = dismissLabel,
                    onClick = onDismiss,
                ),
        ) { measurables, constraints ->
            val width = minOf(maxWidth, constraints.maxWidth - 2 * margin).coerceAtLeast(0)
            val roomAbove = (anchor.top.toInt() - gap - keepTop).coerceAtLeast(0)
            val roomBelow = (constraints.maxHeight - anchor.bottom.toInt() - gap - keepBottom).coerceAtLeast(0)
            val placeable = measurables.single().measure(Constraints(maxWidth = width, maxHeight = maxOf(roomAbove, roomBelow)))
            val x = (anchor.center.x.toInt() - placeable.width / 2).coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
            val y = if (placeable.height <= roomBelow) anchor.bottom.toInt() + gap else anchor.top.toInt() - gap - placeable.height
            layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(x, y) }
        }
    }
}

private object WindowOriginPositionProvider : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        IntOffset.Zero
}

@Composable
internal fun HejtoTitleWithInfo(
    title: String,
    note: String?,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(text = title, style = style, color = color, modifier = Modifier.weight(1f, fill = false))
        if (note != null) HejtoInfoNote(title = title, note = note)
    }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoInfoNotePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            HejtoInfoNote(title = "Dymki", note = "Nowa rozmowa unosi się nad aplikacjami. Najpierw wyjaśnimy, co widać w dymku.", modifier = Modifier.padding(16.dp))
        }
    }
}
