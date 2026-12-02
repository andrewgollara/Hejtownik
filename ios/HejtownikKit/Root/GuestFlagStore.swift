import Foundation

public protocol GuestFlagStore: AnyObject {
    func load() -> Bool
    func save(_ value: Bool)
}

public final class UserDefaultsGuestFlagStore: GuestFlagStore {
    public static let key = "browse_as_guest"
    private let defaults: UserDefaults

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    public func load() -> Bool { defaults.bool(forKey: Self.key) }

    public func save(_ value: Bool) { defaults.set(value, forKey: Self.key) }
}

public final class InMemoryGuestFlagStore: GuestFlagStore {
    public var value: Bool

    public init(_ value: Bool = false) {
        self.value = value
    }

    public func load() -> Bool { value }

    public func save(_ value: Bool) { self.value = value }
}
