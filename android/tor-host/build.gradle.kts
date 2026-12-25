import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.ZipFile













val moduleAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")

val torAndroidPin: String = libs.versions.torAndroid.get()


val torModuleVersionPin: String = torAndroidPin

object TorAar {

    private val sixteenKbAbis = setOf("arm64-v8a", "x86_64")


    private val elfMachine = mapOf("arm64-v8a" to 183, "armeabi-v7a" to 40, "x86_64" to 62)

    fun sha256Hex(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    class Lib(val abi: String, val bytes: ByteArray) {
        val sha256: String get() = sha256Hex(bytes)
        val size: Long get() = bytes.size.toLong()
    }

    fun readLibs(aar: File, abis: List<String>): List<Lib> = ZipFile(aar).use { zip ->
        val jni = zip.entries().asSequence().filter { !it.isDirectory && it.name.startsWith("jni/") }.map { it.name }.toList()
        val expected = abis.map { "jni/$it/libtor.so" }.toSet()
        val unexpected = jni.filter { it !in expected }
        check(unexpected.isEmpty()) { "${aar.name} has native files this build does not know: $unexpected (expected only $expected)" }
        val missing = expected - jni.toSet()
        check(missing.isEmpty()) { "${aar.name} lacks $missing" }
        abis.map { abi ->
            val bytes = zip.getInputStream(zip.getEntry("jni/$abi/libtor.so")).use { it.readBytes() }
            checkElf(abi, bytes)
            Lib(abi, bytes)
        }
    }

    private fun checkElf(abi: String, bytes: ByteArray) {
        check(bytes.size > 64 && bytes[0] == 0x7f.toByte() && bytes[1] == 'E'.code.toByte() && bytes[2] == 'L'.code.toByte() && bytes[3] == 'F'.code.toByte()) { "$abi: not an ELF file" }
        val is64 = when (bytes[4].toInt()) { 1 -> false; 2 -> true; else -> error("$abi: unknown ELF class") }
        check(bytes[5].toInt() == 1) { "$abi: not little endian" }
        check(is64 == (abi in sixteenKbAbis)) { "$abi: ELF class does not match the ABI" }
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        check((b.getShort(18).toInt() and 0xffff) == elfMachine.getValue(abi)) { "$abi: wrong e_machine ${b.getShort(18)}" }
        val phoff = if (is64) b.getLong(0x20).toInt() else b.getInt(0x1C)
        val phentsize = (if (is64) b.getShort(0x36) else b.getShort(0x2A)).toInt() and 0xffff
        val phnum = (if (is64) b.getShort(0x38) else b.getShort(0x2C)).toInt() and 0xffff
        var loads = 0
        for (i in 0 until phnum) {
            val ph = phoff + i * phentsize
            if (b.getInt(ph) != 1) continue
            loads++
            val align = if (is64) b.getLong(ph + 0x30) else (b.getInt(ph + 0x1C).toLong() and 0xffffffffL)
            if (abi in sixteenKbAbis) check(align >= 0x4000) { "$abi: a PT_LOAD segment is aligned to $align, 16 KB (0x4000) is required" }
        }
        check(loads > 0) { "$abi: no PT_LOAD segment" }
    }
}

abstract class TorAarTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val aar: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val checksums: RegularFileProperty

    @get:Input
    abstract val abis: ListProperty<String>

    @get:Input
    abstract val torAndroidVersion: Property<String>

    @get:Input
    abstract val moduleVersion: Property<String>

    protected fun libs(): List<TorAar.Lib> {
        val file = aar.singleFile
        val versionShape = Regex("[0-9A-Za-z][0-9A-Za-z._-]*")
        check(versionShape.matches(torAndroidVersion.get()) && versionShape.matches(moduleVersion.get())) { "the tor-android version and the module version must look like 0.4.9.18.1" }
        check(file.name == "tor-android-${torAndroidVersion.get()}.aar") { "resolved ${file.name}, expected tor-android-${torAndroidVersion.get()}.aar" }
        val recorded = checksums.get().asFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull { line -> Regex("""([0-9a-f]{64})\s+\*?(\S+)""").matchEntire(line)?.destructured }.associate { (sha, name) -> name to sha }
        val expected = recorded[file.name]
            ?: throw GradleException("android/tor-host/tor-android.sha256 has no checksum for ${file.name}: a version bump must record the new one")
        val actual = TorAar.sha256Hex(file.readBytes())
        if (actual != expected) {
            throw GradleException("${file.name} has SHA-256 $actual, but android/tor-host/tor-android.sha256 pins $expected. Refusing to build a Tor module from it.")
        }
        return TorAar.readLibs(file, abis.get())
    }
}


abstract class GenerateTorModulePins : TorAarTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val libs = libs()
        val target = outputDir.get().asFile.resolve("pl/hejtownik/tor/TorModulePins.kt")
        target.parentFile.mkdirs()
        val pins = libs.joinToString("\n") { "            TorModulePin(\"${it.abi}\", \"${it.sha256}\", ${it.size}L)," }
        target.writeText(
            listOf(
                "// GENERATED by :android:tor-host:generateTorModulePins from tor-android ${torAndroidVersion.get()}. DO NOT EDIT; it is rewritten on every build.",
                "// The SHA-256 and the exact length of jni/<abi>/libtor.so inside the pinned AAR: the only thing the app accepts as its Tor module.",
                "package pl.hejtownik.tor",
                "",
                "object TorModulePins {",
                "    const val TOR_ANDROID_VERSION = \"${torAndroidVersion.get()}\"",
                "    const val MODULE_VERSION = \"${moduleVersion.get()}\"",
                "",
                "    val table: TorModulePinTable = TorModulePinTable(",
                "        MODULE_VERSION,",
                "        listOf(",
                pins,
                "        ),",
                "    )",
                "}",
                "",
            ).joinToString("\n")
        )
    }
}

abstract class AssembleTorModule : TorAarTask() {
    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun assemble() {
        val dir = outputDir.get().asFile
        dir.deleteRecursively()
        dir.mkdirs()
        val version = moduleVersion.get()
        val entries = libs().map { lib ->
            val name = "hejtownik-tor-$version-${lib.abi}.so"
            val file = dir.resolve(name)
            file.writeBytes(lib.bytes)

            dir.resolve("hejtownik-tor-$version-${lib.abi}.sha256").writeText("${lib.sha256}  $name\n")
            check(TorAar.sha256Hex(file.readBytes()) == lib.sha256 && file.length() == lib.size) { "$name was not written correctly" }
            """    {"abi": "${lib.abi}", "file": "$name", "sha256": "${lib.sha256}", "size": ${lib.size}}"""
        }
        dir.resolve("hejtownik-tor-$version-manifest.json").writeText(
            "{\n  \"moduleVersion\": \"$version\",\n  \"torAndroidVersion\": \"${torAndroidVersion.get()}\",\n  \"files\": [\n${entries.joinToString(",\n")}\n  ]\n}\n"
        )
        logger.lifecycle("Tor module ${version}: ${entries.size} files in $dir")
    }
}

abstract class VerifyTorModuleAssets : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pinsSource: RegularFileProperty

    @get:Input
    @get:Optional
    abstract val assetsDir: Property<String>

    @TaskAction
    fun verify() {
        val dir = File(assetsDir.orNull ?: throw GradleException("Pass the folder of the assets: -PtorModuleAssets=<dir>"))
        val text = pinsSource.get().asFile.readText()
        val version = Regex("""MODULE_VERSION = "([^"]+)"""").find(text)?.groupValues?.get(1) ?: throw GradleException("no MODULE_VERSION in the generated pins")
        val pins = Regex("""TorModulePin\("([^"]+)", "([0-9a-f]{64})", (\d+)L\)""").findAll(text).map { Triple(it.groupValues[1], it.groupValues[2], it.groupValues[3].toLong()) }.toList()
        if (pins.isEmpty()) throw GradleException("no pins in the generated TorModulePins.kt")
        val problems = mutableListOf<String>()
        for ((abi, sha, size) in pins) {
            val file = dir.resolve("hejtownik-tor-$version-$abi.so")
            when {
                !file.isFile -> problems += "${file.name}: missing"
                file.length() != size -> problems += "${file.name}: ${file.length()} bytes, the app pins $size"
                TorAar.sha256Hex(file.readBytes()) != sha -> problems += "${file.name}: SHA-256 differs from the one compiled into the app"
                else -> logger.lifecycle("${file.name}: ok ($size bytes)")
            }
        }
        val known = pins.map { "hejtownik-tor-$version-${it.first}.so" }.toSet()
        dir.listFiles { f -> f.name.startsWith("hejtownik-tor-") && f.name.endsWith(".so") && f.name !in known }.orEmpty().forEach { problems += "${it.name}: not a pinned asset" }
        if (problems.isNotEmpty()) throw GradleException("The Tor module assets do not match the pins of this app:\n  " + problems.joinToString("\n  "))
    }
}

plugins {
    alias(libs.plugins.androidLibrary)
}

android {
    namespace = "pl.hejtownik.tor.host"
    compileSdk = 37

    defaultConfig {
        minSdk = 28
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    jvmToolchain(21)
}

val torAar: Configuration = configurations.detachedConfiguration(
    dependencies.create(libs.tor.android.get().let { "${it.module}:${it.versionConstraint.requiredVersion}@aar" })
).apply { isTransitive = false }

val generateTorModulePins = tasks.register<GenerateTorModulePins>("generateTorModulePins") {
    aar.from(torAar)
    checksums.set(layout.projectDirectory.file("tor-android.sha256"))
    abis.set(moduleAbis)
    torAndroidVersion.set(torAndroidPin)
    moduleVersion.set(torModuleVersionPin)
    outputDir.set(layout.buildDirectory.dir("generated/torModulePins"))
}

val assembleTorModule = tasks.register<AssembleTorModule>("assembleTorModule") {
    group = "build"
    description = "Extracts jni/<abi>/libtor.so from the pinned tor-android AAR into build/tor-module/ as the release assets of the Tor module."
    aar.from(torAar)
    checksums.set(layout.projectDirectory.file("tor-android.sha256"))
    abis.set(moduleAbis)
    torAndroidVersion.set(torAndroidPin)
    moduleVersion.set(torModuleVersionPin)
    outputDir.set(layout.buildDirectory.dir("tor-module"))
}

tasks.register<VerifyTorModuleAssets>("verifyTorModuleAssets") {
    group = "verification"
    description = "Checks the files of -PtorModuleAssets=<dir> against the pins compiled into the app (the release workflow)."
    pinsSource.set(generateTorModulePins.flatMap { it.outputDir.file("pl/hejtownik/tor/TorModulePins.kt") })
    providers.gradleProperty("torModuleAssets").orNull?.let { assetsDir.set(it) }
    outputs.upToDateWhen { false }

    mustRunAfter(assembleTorModule)
}

androidComponents {
    onVariants { variant ->
        variant.sources.kotlin?.addGeneratedSourceDirectory(generateTorModulePins, GenerateTorModulePins::outputDir)
    }
}

dependencies {
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.localbroadcastmanager)
    testImplementation(kotlin("test-junit"))
}
