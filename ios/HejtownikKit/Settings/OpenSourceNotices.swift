import Foundation

public struct OpenSourceNotice: Equatable, Identifiable, Sendable {
    public var id: String { name }
    public let name: String
    public let licence: String
    public let url: String

    public init(name: String, licence: String, url: String) {
        self.name = name
        self.licence = licence
        self.url = url
    }

    public static let all: [OpenSourceNotice] = [
        OpenSourceNotice(name: "Koin", licence: "Apache License 2.0", url: "https://insert-koin.io/"),
        OpenSourceNotice(name: "Kotlin", licence: "Apache License 2.0", url: "https://kotlinlang.org/"),
        OpenSourceNotice(name: "kotlinx.coroutines", licence: "Apache License 2.0", url: "https://github.com/Kotlin/kotlinx.coroutines"),
        OpenSourceNotice(name: "kotlinx.serialization", licence: "Apache License 2.0", url: "https://github.com/Kotlin/kotlinx.serialization"),
        OpenSourceNotice(name: "Ktor", licence: "Apache License 2.0", url: "https://ktor.io/"),
        OpenSourceNotice(name: "SKIE", licence: "Apache License 2.0", url: "https://skie.touchlab.co/"),
    ]
}
