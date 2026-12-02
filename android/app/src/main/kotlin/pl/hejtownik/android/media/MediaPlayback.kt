package pl.hejtownik.android.media

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Stable
class MediaPlayback {

    var activeId: String? by mutableStateOf(null)
        private set

    private val resumes = HashMap<String, Resume>()

    fun isActive(id: String): Boolean = activeId == id

    fun start(id: String) {
        if (activeId != id) resumes.clear()
        activeId = id
    }

    fun stop(id: String) {
        if (activeId == id) {
            activeId = null
            resumes.clear()
        }
    }

    fun stopAll() {
        activeId = null
        resumes.clear()
    }

    fun savePosition(id: String, positionMs: Long, playWhenReady: Boolean = true) {
        if (activeId == id) resumes[id] = Resume(positionMs.coerceAtLeast(0), playWhenReady)
    }

    fun resumeOf(id: String): Resume = resumes[id] ?: Resume(0L, true)
}

data class Resume(val positionMs: Long, val playWhenReady: Boolean)

fun playbackId(postSlug: String, mediaKey: String): String = "$postSlug|$mediaKey"
