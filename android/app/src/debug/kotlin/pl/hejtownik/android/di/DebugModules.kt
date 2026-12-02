package pl.hejtownik.android.di

import android.content.Context
import org.koin.core.module.Module
import pl.hejtownik.android.messages.fakeMessagingModule
import java.io.File

const val FAKE_MESSAGING_FLAG = "fake-messaging.flag"

fun debugModules(context: Context): List<Module> =
    if (File(context.filesDir, FAKE_MESSAGING_FLAG).exists()) listOf(fakeMessagingModule(context.filesDir)) else emptyList()
