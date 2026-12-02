package pl.hejtownik.core.testing

import java.io.File

actual fun readFixture(name: String): String {
    val resource = "fixtures/$name"
    val loader = Thread.currentThread().contextClassLoader ?: FixturesAndroid::class.java.classLoader
    loader?.getResourceAsStream(resource)?.use { return it.readBytes().decodeToString() }

    val file = File("src/commonTest/resources/$resource")
    if (file.isFile) return file.readText(Charsets.UTF_8)
    error("fixture '$name' not found: neither classpath '$resource' nor ${file.absolutePath}")
}

private object FixturesAndroid
