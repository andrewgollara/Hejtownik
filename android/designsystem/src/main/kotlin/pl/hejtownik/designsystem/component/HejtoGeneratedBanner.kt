@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package pl.hejtownik.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.Dp
import java.util.Locale
import pl.hejtownik.designsystem.theme.HejtoSpacing
import pl.hejtownik.designsystem.theme.HejtoStateMetrics
import pl.hejtownik.designsystem.theme.HejtoTheme
import pl.hejtownik.designsystem.theme.HejtownikTheme

internal data class BannerCookie(val x: Float, val y: Float, val size: Float, val rotation: Float, val tone: Int, val shape: Int)

internal const val BannerCookieCount = 9

internal const val BannerTones = 3

internal const val BannerShapes = 4

internal fun bannerCookies(seed: String, count: Int = BannerCookieCount): List<BannerCookie> {
    var state = fnv1a(seed.trim().lowercase(Locale.ROOT))
    fun next(): Long {

        state += -0x61c8864680b583ebL
        var z = state
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
    fun unit(): Float = ((next() ushr 40).toInt()) / 16777216f
    return List(count) { i ->

        val x = (i + 0.15f + 0.7f * unit()) / count
        BannerCookie(
            x = x,
            y = 0.1f + 0.8f * unit(),
            size = 0.55f + 0.7f * unit(),
            rotation = 360f * unit(),
            tone = (next() ushr 1).rem(BannerTones).toInt(),
            shape = (next() ushr 1).rem(BannerShapes).toInt(),
        )
    }
}

private fun fnv1a(text: String): Long {
    var hash = -0x340d631b7bdddcdbL
    for (ch in text) {
        hash = (hash xor ch.code.toLong()) * 0x100000001b3L
    }
    return hash
}

@Composable
fun HejtoGeneratedBanner(seed: String, modifier: Modifier = Modifier) {
    BannerField(seed, MaterialTheme.colorScheme.primaryContainer, cookieAlpha = 1f, modifier)
}

@Composable
internal fun BannerField(seed: String, base: Color, cookieAlpha: Float, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = HejtoTheme.accent
    val tones = listOf(accent.accent.copy(alpha = 0.9f), scheme.primary.copy(alpha = 0.35f), scheme.surface.copy(alpha = 0.55f))
        .map { it.copy(alpha = it.alpha * cookieAlpha) }
    val shapes = listOf(MaterialShapes.Cookie9Sided, MaterialShapes.Cookie6Sided, MaterialShapes.Cookie12Sided, MaterialShapes.Sunny).map { it.toShape() }
    val cookies = bannerCookies(seed)
    Box(
        modifier
            .clearAndSetSemantics { }
            .clipToBounds()
            .background(base)
            .drawWithCache {
                val outlines = cookies.map { cookie ->
                    val side = cookie.size * size.height
                    shapes[cookie.shape].createOutline(Size(side, side), layoutDirection, this)
                }
                onDrawBehind {
                    cookies.forEachIndexed { i, cookie ->
                        val side = cookie.size * size.height
                        translate(cookie.x * size.width - side / 2, cookie.y * size.height - side / 2) {
                            rotate(cookie.rotation, Offset(side / 2, side / 2)) {
                                drawShapeOutline(outlines[i], tones[cookie.tone])
                            }
                        }
                    }
                }
            },
    )
}

@PreviewLightDark
@Composable
private fun HejtoGeneratedBannerPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {
            Column(Modifier.padding(HejtoSpacing.l), verticalArrangement = Arrangement.spacedBy(HejtoSpacing.m)) {
                for (seed in listOf("kasia", "alaMAkota", "boogie", "")) {
                    HejtoGeneratedBanner(seed, Modifier.fillMaxWidth().height(HejtoStateMetrics.bannerHeight))
                }
            }
        }
    }
}

@Composable
fun HejtoGeneratedBanner(seed: String, height: Dp, modifier: Modifier = Modifier) {
    HejtoGeneratedBanner(seed, modifier.fillMaxWidth().height(height))
}
