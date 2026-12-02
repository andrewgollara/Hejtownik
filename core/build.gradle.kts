import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)

    alias(libs.plugins.skie)
}

val iosSimulatorOnly: Boolean = providers.gradleProperty("hejtownik.ios.simulatorOnly").map { it == "true" }.getOrElse(false)

kotlin {
    jvmToolchain(21)

    jvm()

    android {
        namespace = "pl.hejtownik.core"
        compileSdk = 37
        minSdk = 28

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest { }
    }

    val xcf = XCFramework("HejtownikCore")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "HejtownikCore"
            binaryOption("bundleId", "pl.hejtownik.core")
            isStatic = true
            if (!iosSimulatorOnly || target.name == "iosSimulatorArm64") xcf.add(this)
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.ktor.client.core)
            implementation(libs.koin.core)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
            implementation(libs.androidx.datastore.preferences)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
        }
        jvmMain.dependencies {

            implementation(libs.ktor.client.okhttp)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.ktor.client.mock)

            implementation(libs.ktor.client.logging)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

skie {
    analytics {

        enabled.set(false)
    }
}

val syncCoreXCFramework by tasks.registering(Sync::class) {
    group = "ios"
    description = "Builds the debug HejtownikCore.xcframework and copies it into ios/CorePackage for the local SwiftPM binary target."
    dependsOn("assembleHejtownikCoreDebugXCFramework")
    from(layout.buildDirectory.dir("XCFrameworks/debug/HejtownikCore.xcframework"))
    into(rootProject.layout.projectDirectory.dir("ios/CorePackage/HejtownikCore.xcframework"))
}
