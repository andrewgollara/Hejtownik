package pl.hejtownik.android.ui.route

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

internal object SecretLineMask : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(AnnotatedString(maskSecretLines(text.text)), OffsetMapping.Identity)
}

private val SecretLine = Regex("""^(\s*(?:PrivateKey|PresharedKey)\s*=\s*)(\S.*?)(\s*)$""", RegexOption.IGNORE_CASE)

internal fun maskSecretLines(text: String): String =
    text.split('\n').joinToString("\n") { line ->
        val hit = SecretLine.matchEntire(line.removeSuffix("\r"))
        if (hit == null) {
            line
        } else {
            val (prefix, value, trailing) = hit.destructured
            val carriage = if (line.endsWith("\r")) "\r" else ""
            prefix + "•".repeat(value.length) + trailing + carriage
        }
    }
