import org.gradle.process.CommandLineArgumentProvider



val appVersionName: String = providers.fileContents(rootProject.layout.projectDirectory.file("gradle/app-version.properties"))
    .asText.get().lineSequence()
    .map { it.trim() }.firstOrNull { it.startsWith("versionName=") }
    ?.substringAfter("=")?.trim()
    ?: error("gradle/app-version.properties has no versionName=MAJOR.MINOR.PATCH line")
val appVersionCode: Int = run {
    val parts = Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersionName)?.destructured?.toList()?.map { it.toInt() }
        ?: error("versionName '$appVersionName' must be MAJOR.MINOR.PATCH (digits only)")
    check(parts[1] < 100 && parts[2] < 100) { "MINOR and PATCH of '$appVersionName' must stay below 100 (versionCode derivation)" }
    parts[0] * 10_000 + parts[1] * 100 + parts[2]
}







val signingKeys = listOf(
    Triple("storeFile", "HEJTO_KEYSTORE_FILE", "keystore file"),
    Triple("storePassword", "HEJTO_KEYSTORE_PASSWORD", "keystore password"),
    Triple("keyAlias", "HEJTO_KEY_ALIAS", "key alias"),
    Triple("keyPassword", "HEJTO_KEY_PASSWORD", "key password"),
)
val keystoreProperties: Map<String, String> = providers.fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
    .asText.map { text ->
        text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && "=" in it }
            .associate { it.substringBefore("=").trim() to it.substringAfter("=").trim() }
    }.orElse(emptyMap()).get()
val signingValues: Map<String, String> = signingKeys.mapNotNull { (key, env, _) ->
    (providers.environmentVariable(env).orNull?.takeIf { it.isNotBlank() } ?: keystoreProperties[key]?.takeIf { it.isNotBlank() })
        ?.let { key to it }
}.toMap()
val signingMissing: List<String> = signingKeys.filter { it.first !in signingValues }.map { "${it.third} (${it.second} or ${it.first} in keystore.properties)" }
val requireSigning: Boolean = providers.environmentVariable("HEJTO_REQUIRE_SIGNING").orNull == "true"
val signingFile: java.io.File? = signingValues["storeFile"]?.let { rootProject.file(it) }





val torModuleBaseUrl: String = providers.gradleProperty("torModuleBaseUrl").orNull.orEmpty().trim().also { url ->
    if (url.isNotEmpty()) {
        check(Regex("""https://[A-Za-z0-9.-]+(:\d+)?(/[A-Za-z0-9._~/-]*)?""").matches(url)) { "torModuleBaseUrl must be an https address without userinfo, query or odd characters, got '$url'" }
    }
}






val torModulePublishedGiven: String = providers.gradleProperty("torModulePublished").orNull.orEmpty().trim()
val torModulePublished: Boolean = when (torModulePublishedGiven) {
    "", "false" -> false
    "true" -> true
    else -> error("torModulePublished must be true or false, got '$torModulePublishedGiven'")
}

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.kotlinCompose)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.roborazzi)
}





abstract class CopyLoreGuide : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val guide: RegularFileProperty

    @get:OutputDirectory
    abstract val assetsDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = assetsDir.get().asFile
        target.deleteRecursively()
        target.mkdirs()
        guide.get().asFile.copyTo(target.resolve("lore-guide.pl.md"), overwrite = true)
    }
}

class LoreTestProperties(
    @get:Internal val doc: Provider<RegularFile>,
    @get:Internal val assetsDir: Provider<Directory>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf(
        "-Dlore.doc=${doc.get().asFile.absolutePath}",
        "-Dlore.asset=${assetsDir.get().file("lore-guide.pl.md").asFile.absolutePath}",
    )
}

class MergedManifestProperty(
    @get:Internal val variant: String,
    @get:Internal val manifest: Provider<RegularFile>,
) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-Dmerged.manifest.$variant=${manifest.get().asFile.absolutePath}")
}

androidComponents {
    onVariants { variant ->
        val capitalised = variant.name.replaceFirstChar { it.uppercase() }

        val mergedManifest = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        tasks.withType<Test>().configureEach {
            if (name.startsWith("test") && name.endsWith("UnitTest")) {


                maxHeapSize = "1g"

                systemProperty("hejtownik.torModulePublished", torModulePublishedGiven)
                inputs.file(mergedManifest).withPropertyName("mergedManifest${capitalised}").withPathSensitivity(PathSensitivity.NONE)
                jvmArgumentProviders.add(MergedManifestProperty(variant.name, mergedManifest))
            }
        }
        val loreDoc = rootProject.layout.projectDirectory.file("docs/lore/lore-guide.pl.md")
        val copyLoreGuide = tasks.register<CopyLoreGuide>("copy${capitalised}LoreGuide") {
            guide.set(loreDoc)
        }
        variant.sources.assets?.addGeneratedSourceDirectory(copyLoreGuide, CopyLoreGuide::assetsDir)
        tasks.withType<Test>().configureEach {
            if (name == "test${capitalised}UnitTest") {
                dependsOn(copyLoreGuide)
                inputs.file(loreDoc).withPropertyName("loreDoc").withPathSensitivity(PathSensitivity.NONE)
                inputs.dir(copyLoreGuide.flatMap { it.assetsDir }).withPropertyName("loreAssets").withPathSensitivity(PathSensitivity.NONE)
                jvmArgumentProviders.add(LoreTestProperties(providers.provider { loreDoc }, copyLoreGuide.flatMap { it.assetsDir }))
            }
        }
    }
}

android {
    namespace = "pl.hejtownik.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "pl.hejtownik.app"
        minSdk = 28
        targetSdk = 37
        versionCode = appVersionCode
        versionName = appVersionName


        buildConfigField("boolean", "MODERATOR_WRITES", "true")

        buildConfigField("boolean", "TOR_MODULE_PUBLISHED", torModulePublished.toString())
    }




    flavorDimensions += "distribution"
    productFlavors {




        create("github") {
            dimension = "distribution"
            buildConfigField("boolean", "ROUTE_SETTINGS", "true")
            buildConfigField("boolean", "ROUTE_TOR", "true")
            buildConfigField("boolean", "ROUTE_WIREGUARD", "true")
        }
        create("play") {
            dimension = "distribution"
            buildConfigField("boolean", "ROUTE_SETTINGS", "true")
            buildConfigField("boolean", "ROUTE_TOR", "false")
            buildConfigField("boolean", "ROUTE_WIREGUARD", "false")
        }
    }

    signingConfigs {
        if (signingMissing.isEmpty() && signingFile != null) {
            create("release") {
                storeFile = signingFile
                storePassword = signingValues.getValue("storePassword")
                keyAlias = signingValues.getValue("keyAlias")
                keyPassword = signingValues.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "TOR_MODULE_BASE_URL", "\"$torModuleBaseUrl\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            isDebuggable = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")

            if (signingMissing.isEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }



    androidResources { localeFilters += listOf("pl", "en") }


    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }


    packaging {
        jniLibs {
            excludes += "**/libtor.so"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true

        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    jvmToolchain(21)
}


val checkReleaseSigning = tasks.register("checkReleaseSigning") {
    val missing = signingMissing
    val partial = signingValues.isNotEmpty() && signingMissing.isNotEmpty()
    val demanded = requireSigning
    val keystore = signingFile
    doLast {
        if (partial) throw GradleException("Release signing is half configured; missing: ${missing.joinToString(", ")}. Set all four or none (docs/release.md).")
        if (missing.isNotEmpty() && demanded) throw GradleException("HEJTO_REQUIRE_SIGNING=true but no signing configuration was found. Set HEJTO_KEYSTORE_FILE, HEJTO_KEYSTORE_PASSWORD, HEJTO_KEY_ALIAS and HEJTO_KEY_PASSWORD, or create keystore.properties (docs/release.md).")
        if (keystore != null && !keystore.isFile) throw GradleException("The release keystore file does not exist: $keystore")
        if (missing.isNotEmpty()) logger.lifecycle("Release signing: not configured, the release APK will be UNSIGNED (docs/release.md).")
    }
}


tasks.matching { it.name.startsWith("pre") && it.name.endsWith("ReleaseBuild") }.configureEach { dependsOn(checkReleaseSigning) }





tasks.register("testDebugUnitTest") { dependsOn("testGithubDebugUnitTest", ":android:tor-host:testDebugUnitTest") }
tasks.register("verifyRoborazziDebug") { dependsOn("verifyRoborazziGithubDebug") }
tasks.register("lintDebug") { dependsOn("lintGithubDebug") }

dependencies {
    implementation(project(":core"))
    implementation(project(":android:designsystem"))


    implementation(project(":android:tor-host"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.koin.core)
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor3)
    implementation(libs.coil.gif)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.work.runtime.ktx)


    "githubImplementation"(libs.wireguard.tunnel)

    "githubImplementation"(libs.androidx.webkit)
    debugImplementation(libs.androidx.compose.ui.tooling)



    testImplementation(kotlin("test-junit"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)


    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
}
