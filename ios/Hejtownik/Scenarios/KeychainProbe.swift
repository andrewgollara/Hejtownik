import Foundation
import HejtownikCore

enum KeychainProbe {
    static let service = "pl.hejtownik.probe"

    static func run() async -> Bool {
        let store = PlatformSecretStore(service: service)
        let key = "probe"
        let value = "hejtownik-\(UInt32.random(in: 0...UInt32.max))"
        do {
            try await store.write(key: key, value: value)
            let readBack = try await store.read(key: key)
            try await store.remove(key: key)
            let afterRemove = try await store.read(key: key)
            return readBack == value && afterRemove == nil
        } catch {
            return false
        }
    }

    static func report(_ ok: Bool) {
        let line = "KEYCHAIN_PROBE=\(ok ? "ok" : "failed")\n"
        FileHandle.standardOutput.write(Data(line.utf8))
    }
}
