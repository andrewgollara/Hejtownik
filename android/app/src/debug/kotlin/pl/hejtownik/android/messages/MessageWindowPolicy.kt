package pl.hejtownik.android.messages

import android.content.Context
import pl.hejtownik.android.di.FAKE_MESSAGING_FLAG
import java.io.File

const val KEEP_SECURE_FLAG = "fake-messaging-secure.flag"

fun messagesAreSecure(context: Context): Boolean {
    val files = context.filesDir
    return !File(files, FAKE_MESSAGING_FLAG).exists() || File(files, KEEP_SECURE_FLAG).exists()
}
