import Foundation
import Observation
import SwiftUI

public enum AppearanceChoice: String, CaseIterable, Equatable, Sendable {
    case system, light, dark

    public var title: String {
        switch self {
        case .system: return "Jak w systemie"
        case .light: return "Jasny"
        case .dark: return "Ciemny"
        }
    }

    public var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

public protocol AppearanceStore: AnyObject {
    func load() -> AppearanceChoice
    func save(_ choice: AppearanceChoice)
}

public final class UserDefaultsAppearanceStore: AppearanceStore {
    private static let key = "appearance"
    private let defaults: UserDefaults

    public init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    public func load() -> AppearanceChoice {
        AppearanceChoice(rawValue: defaults.string(forKey: UserDefaultsAppearanceStore.key) ?? "") ?? .system
    }

    public func save(_ choice: AppearanceChoice) {
        defaults.set(choice.rawValue, forKey: UserDefaultsAppearanceStore.key)
    }
}

public final class InMemoryAppearanceStore: AppearanceStore {
    public var value: AppearanceChoice

    public init(_ value: AppearanceChoice = .system) {
        self.value = value
    }

    public func load() -> AppearanceChoice { value }

    public func save(_ choice: AppearanceChoice) { value = choice }
}

@Observable @MainActor
public final class AppearanceModel {
    public private(set) var choice: AppearanceChoice
    private let store: AppearanceStore

    public init(store: AppearanceStore) {
        self.store = store
        choice = store.load()
    }

    public func select(_ value: AppearanceChoice) {
        guard value != choice else { return }
        choice = value
        store.save(value)
    }
}
