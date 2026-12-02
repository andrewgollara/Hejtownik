package pl.hejtownik.core.auth

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecItemUpdate
import platform.Security.errSecDuplicateItem
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class KeychainSecretStore(
    private val service: String = "pl.hejtownik.core",
    private val ioContext: CoroutineContext = Dispatchers.Default,
) : SecretStore {

    override suspend fun read(key: String): String? = withContext(ioContext) {
        swallowingFailures<String?>(null) {
            memScoped {
                val result = alloc<CFTypeRefVar>()
                val status = withItemQuery(key) { query ->
                    CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
                    CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
                    SecItemCopyMatching(query, result.ptr)
                }
                if (status != errSecSuccess) return@memScoped null
                val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
                NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
            }
        }
    }

    override suspend fun write(key: String, value: String) {
        withContext(ioContext) {
            swallowingFailures(Unit) {
                retained(value.toNSData()) { cfData ->

                    var status = update(key, cfData)
                    if (status == errSecItemNotFound) {
                        status = add(key, cfData)
                        if (status == errSecDuplicateItem) update(key, cfData)
                    }

                }
            }
        }
    }

    override suspend fun remove(key: String) {

        withContext(ioContext) {
            swallowingFailures(Unit) { withItemQuery(key) { query -> SecItemDelete(query) } }
        }
    }

    private fun update(key: String, cfData: CFTypeRef?): Int =
        withItemQuery(key) { query ->
            withDictionary { attributes ->
                CFDictionaryAddValue(attributes, kSecValueData, cfData)
                CFDictionaryAddValue(attributes, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                SecItemUpdate(query, attributes)
            }
        }

    private fun add(key: String, cfData: CFTypeRef?): Int =
        withItemQuery(key) { query ->
            CFDictionaryAddValue(query, kSecValueData, cfData)
            CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            SecItemAdd(query, null)
        }

    private fun String.toNSData(): NSData {
        val bytes = encodeToByteArray()
        if (bytes.isEmpty()) return NSData()
        return bytes.usePinned { pinned -> NSData.create(bytes = pinned.addressOf(0), length = bytes.size.convert()) }
    }

    private inline fun <T> retained(value: Any?, block: (CFTypeRef?) -> T): T {
        val ref = CFBridgingRetain(value)
        try {
            return block(ref)
        } finally {
            CFBridgingRelease(ref)
        }
    }

    private inline fun <T> withDictionary(block: (CFMutableDictionaryRef?) -> T): T {
        val dictionary = CFDictionaryCreateMutable(null, 0, null, null)
        try {
            return block(dictionary)
        } finally {
            CFRelease(dictionary)
        }
    }

    private inline fun <T> withItemQuery(key: String, block: (CFMutableDictionaryRef?) -> T): T =
        retained(service) { cfService ->
            retained(key) { cfKey ->
                withDictionary { query ->
                    CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
                    CFDictionaryAddValue(query, kSecAttrService, cfService)
                    CFDictionaryAddValue(query, kSecAttrAccount, cfKey)
                    block(query)
                }
            }
        }
}
