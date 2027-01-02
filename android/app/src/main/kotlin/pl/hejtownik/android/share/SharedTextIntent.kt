package pl.hejtownik.android.share

import android.content.Intent
import android.os.Bundle
import pl.hejtownik.core.share.SharedPost
import pl.hejtownik.core.share.SharedPostParser

private const val PLAIN_TEXT = "text/plain"

fun takeSharedPost(intent: Intent?): SharedPost? {
    if (intent == null || intent.action != Intent.ACTION_SEND || intent.type != PLAIN_TEXT) return null
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null
    intent.action = null
    val text: String?
    val subject: String?
    try {
        text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
    } catch (_: RuntimeException) {
        intent.replaceExtras(null as Bundle?)
        return null
    }
    try {
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.removeExtra(Intent.EXTRA_SUBJECT)
    } catch (_: RuntimeException) {
        intent.replaceExtras(null as Bundle?)
    }
    return SharedPostParser.parse(text, subject)
}
