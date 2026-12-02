package pl.hejtownik.designsystem.markdown

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class SpoilerReveal {
    private var revealedFor: String? by mutableStateOf(null)

    fun isRevealed(content: String): Boolean = revealedFor == content

    fun reveal(content: String) {
        revealedFor = content
    }
}
