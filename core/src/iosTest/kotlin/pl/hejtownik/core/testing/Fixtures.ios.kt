@file:OptIn(ExperimentalForeignApi::class)

package pl.hejtownik.core.testing

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.stringWithContentsOfFile

actual fun readFixture(name: String): String {
    val path = "src/commonTest/resources/fixtures/$name"
    val text = NSString.stringWithContentsOfFile(path, encoding = NSUTF8StringEncoding, error = null)
    return text ?: error("fixture '$name' not found at ${NSFileManager.defaultManager.currentDirectoryPath}/$path")
}
