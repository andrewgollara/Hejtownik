@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewFontScale
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme
import pl.hejtownik.designsystem.theme.MinTouchTarget

enum class HejtoStateKind { Waiting, Empty, Offline, Locked, Celebrating }

internal enum class FaceEyes { Round, Sleepy, Crossed, Down, Happy }

internal enum class FaceMouth { Small, Flat, Wavy, Smile, Grin }

internal data class StateFace(val eyes: FaceEyes, val mouth: FaceMouth, val drop: Float)

internal fun HejtoStateKind.face(): StateFace = when (this) {
    HejtoStateKind.Waiting -> StateFace(FaceEyes.Round, FaceMouth.Small, 0f)
    HejtoStateKind.Empty -> StateFace(FaceEyes.Sleepy, FaceMouth.Flat, 0f)
    HejtoStateKind.Offline -> StateFace(FaceEyes.Crossed, FaceMouth.Wavy, 0.02f)
    HejtoStateKind.Locked -> StateFace(FaceEyes.Down, FaceMouth.Flat, 0.1f)
    HejtoStateKind.Celebrating -> StateFace(FaceEyes.Happy, FaceMouth.Grin, 0f)
}

@Composable
fun HejtoStateFigure(kind: HejtoStateKind, modifier: Modifier = Modifier, size: Dp = HejtoStateMetrics.figure) {
    val body = when (kind) {
        HejtoStateKind.Waiting -> MaterialShapes.Cookie9Sided
        HejtoStateKind.Empty -> MaterialShapes.Ghostish
        HejtoStateKind.Offline -> MaterialShapes.Puffy
        HejtoStateKind.Locked -> MaterialShapes.Arch
        HejtoStateKind.Celebrating -> MaterialShapes.SoftBurst
    }.toShape()
    val scheme = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent
    val container = if (kind == HejtoStateKind.Celebrating) accent.accent else scheme.primaryContainer
    val ink = if (kind == HejtoStateKind.Celebrating) accent.onAccent else scheme.onPrimaryContainer
    val face = remember(kind) { kind.face() }
    Canvas(modifier.size(size).clearAndSetSemantics { }) {
        val outline = body.createOutline(this.size, layoutDirection, this)
        drawShapeOutline(outline, container)
        drawFace(face, ink)
    }
}

internal fun DrawScope.drawShapeOutline(outline: Outline, color: Color) {
    when (outline) {
        is Outline.Generic -> drawPath(outline.path, color)
        is Outline.Rectangle -> drawRect(color, Offset(outline.rect.left, outline.rect.top), Size(outline.rect.width, outline.rect.height))
        is Outline.Rounded -> drawPath(Path().apply { addRoundRect(outline.roundRect) }, color)
    }
}

private fun DrawScope.drawFace(face: StateFace, ink: Color) {
    val s = size.minDimension
    val cx = size.width / 2f
    val eyeY = size.height / 2f + (face.drop - 0.05f) * s
    val eyeDx = 0.17f * s
    val r = 0.05f * s
    val stroke = Stroke(width = 0.04f * s, cap = StrokeCap.Round)
    for (side in listOf(-1f, 1f)) {
        val ex = cx + side * eyeDx
        when (face.eyes) {
            FaceEyes.Round -> drawCircle(ink, r, Offset(ex, eyeY))
            FaceEyes.Down -> drawCircle(ink, r * 0.8f, Offset(ex, eyeY + r * 0.6f))
            FaceEyes.Sleepy -> drawArc(ink, 20f, 140f, false, Offset(ex - r * 1.4f, eyeY - r * 1.4f), Size(r * 2.8f, r * 2.8f), style = stroke)
            FaceEyes.Happy -> drawArc(ink, 200f, 140f, false, Offset(ex - r * 1.4f, eyeY - r * 0.4f), Size(r * 2.8f, r * 2.8f), style = stroke)
            FaceEyes.Crossed -> {
                drawLine(ink, Offset(ex - r, eyeY - r), Offset(ex + r, eyeY + r), stroke.width, StrokeCap.Round)
                drawLine(ink, Offset(ex - r, eyeY + r), Offset(ex + r, eyeY - r), stroke.width, StrokeCap.Round)
            }
        }
    }
    val mouthY = eyeY + 0.2f * s
    val w = 0.22f * s
    when (face.mouth) {
        FaceMouth.Small -> drawCircle(ink, r * 0.7f, Offset(cx, mouthY))
        FaceMouth.Flat -> drawLine(ink, Offset(cx - w / 2, mouthY), Offset(cx + w / 2, mouthY), stroke.width, StrokeCap.Round)
        FaceMouth.Wavy -> {
            val wave = 0.035f * s
            val path = Path().apply {
                moveTo(cx - w / 2, mouthY)
                quadraticTo(cx - w / 4, mouthY - wave * 2, cx, mouthY)
                quadraticTo(cx + w / 4, mouthY + wave * 2, cx + w / 2, mouthY)
            }
            drawPath(path, ink, style = stroke)
        }
        FaceMouth.Smile -> drawArc(ink, 20f, 140f, false, Offset(cx - w / 2, mouthY - w / 2), Size(w, w), style = stroke)
        FaceMouth.Grin -> drawArc(ink, 0f, 180f, true, Offset(cx - w / 2, mouthY - w / 4), Size(w, w * 0.8f))
    }
}

@Composable
fun HejtoState(
    kind: HejtoStateKind,
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    figureSize: Dp = HejtoStateMetrics.figure,
    preview: (@Composable () -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = HejtoSpacing.xl, vertical = HejtoSpacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l),
    ) {
        HejtoStateFigure(kind, size = figureSize)
        Column(
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(HejtoSpacing.s),
        ) {
            Text(text = title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            if (body != null) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        preview?.invoke()
        action?.invoke()
    }
}

@Composable
fun HejtoStateAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = MinTouchTarget)) { Text(text) }
}

@PreviewLightDark
@PreviewFontScale
@Composable
private fun HejtoStatePreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(verticalArrangement = Arrangement.spacedBy(HejtoSpacing.l)) {
                for (kind in HejtoStateKind.entries) {
                    HejtoState(kind = kind, title = "Cicho tu.", body = "Odśwież albo zmień widok.", action = { HejtoStateAction("Spróbuj ponownie", {}) })
                }
            }
        }
    }
}
