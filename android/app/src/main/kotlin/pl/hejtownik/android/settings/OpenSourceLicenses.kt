package pl.hejtownik.android.settings

import androidx.annotation.RawRes
import pl.hejtownik.android.R

data class OpenSourceLicense(
    val name: String,
    val licence: String,
    val url: String,
    val groups: List<String> = emptyList(),
)

private const val APACHE_2 = "Apache License 2.0"
private const val MIT = "MIT License"

val OpenSourceLicenses: List<OpenSourceLicense> = (listOf(
    OpenSourceLicense("Accompanist", APACHE_2, "https://google.github.io/accompanist/", listOf("com.google.accompanist")),
    OpenSourceLicense("Coil", APACHE_2, "https://coil-kt.github.io/coil/", listOf("io.coil-kt.coil3")),
    OpenSourceLicense("Google Guava", APACHE_2, "https://github.com/google/guava", listOf("com.google.guava")),
    OpenSourceLicense("JetBrains Annotations", APACHE_2, "https://github.com/JetBrains/java-annotations", listOf("org.jetbrains")),
    OpenSourceLicense(
        "JetBrains Compose Multiplatform", APACHE_2, "https://github.com/JetBrains/compose-multiplatform",
        listOf("org.jetbrains.compose.animation", "org.jetbrains.compose.foundation", "org.jetbrains.compose.runtime", "org.jetbrains.compose.ui", "org.jetbrains.androidx.lifecycle", "org.jetbrains.androidx.savedstate"),
    ),
    OpenSourceLicense("Jetpack Activity", APACHE_2, "https://developer.android.com/jetpack/androidx/releases/activity", listOf("androidx.activity")),
    OpenSourceLicense("Jetpack Compose (UI, animacje, Material 3)", APACHE_2, "https://developer.android.com/jetpack/compose", listOf("androidx.compose")),
    OpenSourceLicense("Jetpack DataStore", APACHE_2, "https://developer.android.com/topic/libraries/architecture/datastore", listOf("androidx.datastore")),
    OpenSourceLicense("Jetpack Graphics Shapes", APACHE_2, "https://developer.android.com/jetpack/androidx/releases/graphics", listOf("androidx.graphics")),
    OpenSourceLicense("Jetpack Lifecycle", APACHE_2, "https://developer.android.com/jetpack/androidx/releases/lifecycle", listOf("androidx.lifecycle")),
    OpenSourceLicense("Jetpack Media3 (ExoPlayer)", APACHE_2, "https://developer.android.com/media/media3", listOf("androidx.media3")),
    OpenSourceLicense("Jetpack Navigation 3", APACHE_2, "https://developer.android.com/guide/navigation/navigation-3", listOf("androidx.navigation3")),
    OpenSourceLicense("Jetpack WorkManager", APACHE_2, "https://developer.android.com/jetpack/androidx/releases/work", listOf("androidx.work")),
    OpenSourceLicense("JSpecify", APACHE_2, "https://jspecify.dev/", listOf("org.jspecify")),
    OpenSourceLicense("Kermit", APACHE_2, "https://kermit.touchlab.co/", listOf("co.touchlab")),
    OpenSourceLicense("Koin", APACHE_2, "https://insert-koin.io/", listOf("io.insert-koin")),
    OpenSourceLicense("Kotlin", APACHE_2, "https://kotlinlang.org/", listOf("org.jetbrains.kotlin")),
    OpenSourceLicense("kotlinx.coroutines", APACHE_2, "https://github.com/Kotlin/kotlinx.coroutines", listOf("org.jetbrains.kotlinx")),
    OpenSourceLicense("kotlinx.serialization", APACHE_2, "https://github.com/Kotlin/kotlinx.serialization"),
    OpenSourceLicense("Ktor", APACHE_2, "https://ktor.io/", listOf("io.ktor")),
    OpenSourceLicense("Multiplatform Markdown Renderer", APACHE_2, "https://github.com/mikepenz/multiplatform-markdown-renderer", listOf("com.mikepenz")),
    OpenSourceLicense("OkHttp", APACHE_2, "https://square.github.io/okhttp/", listOf("com.squareup.okhttp3")),
    OpenSourceLicense("Okio", APACHE_2, "https://square.github.io/okio/", listOf("com.squareup.okio")),
    OpenSourceLicense(
        "Pozostałe biblioteki AndroidX", APACHE_2, "https://developer.android.com/jetpack/androidx",
        listOf(
            "androidx.annotation", "androidx.appcompat", "androidx.arch.core", "androidx.autofill", "androidx.collection", "androidx.concurrent",
            "androidx.core", "androidx.cursoradapter", "androidx.customview", "androidx.drawerlayout", "androidx.emoji2", "androidx.exifinterface",
            "androidx.fragment", "androidx.interpolator", "androidx.loader", "androidx.navigationevent", "androidx.profileinstaller",
            "androidx.recyclerview", "androidx.resourceinspection", "androidx.room", "androidx.savedstate", "androidx.sqlite", "androidx.startup", "androidx.tracing",
            "androidx.vectordrawable", "androidx.versionedparcelable", "androidx.viewpager", "androidx.window",
        ),
    ),
    OpenSourceLicense("SLF4J", MIT, "https://www.slf4j.org/", listOf("org.slf4j")),
) + distributionLicenses).sortedBy { it.name.lowercase() }


data class FontLicense(
    val name: String,
    val copyright: String,
    val licence: String,
    val url: String,
    val usedFor: String,
    @RawRes val licenceText: Int,
)

private const val OFL = "SIL Open Font License 1.1"

val FontLicenses: List<FontLicense> = listOf(
    FontLicense(
        name = "Bricolage Grotesque",
        copyright = "Copyright 2022 The Bricolage Grotesque Project Authors (https://github.com/ateliertriay/bricolage)",
        licence = OFL,
        url = "https://github.com/ateliertriay/bricolage",
        usedFor = "tytuły",
        licenceText = R.raw.ofl_bricolage_grotesque,
    ),
    FontLicense(
        name = "Roboto Flex",
        copyright = "Copyright 2017 The Roboto Flex Project Authors (https://github.com/TypeNetwork/Roboto-Flex)",
        licence = OFL,
        url = "https://github.com/TypeNetwork/Roboto-Flex",
        usedFor = "tekst",
        licenceText = R.raw.ofl_roboto_flex,
    ),
)
