import Foundation

public enum ImageVariants {

    public static func best(in urls: [String: String], minWidth: Int) -> String? {
        let variants = sized(urls)
        return variants.first(where: { $0.width >= minWidth })?.url ?? variants.last?.url ?? anyURL(urls)
    }

    public static func smallest(in urls: [String: String]) -> String? {
        sized(urls).first?.url ?? anyURL(urls)
    }

    public static func largest(in urls: [String: String]) -> String? {
        sized(urls).last?.url ?? anyURL(urls)
    }

    private struct Variant {
        let width: Int
        let height: Int
        let url: String
    }

    private static func sized(_ urls: [String: String]) -> [Variant] {
        urls.compactMap { key, url -> Variant? in
            let parts = key.split(separator: "x", maxSplits: 1, omittingEmptySubsequences: false)
            guard parts.count == 2, let width = Int(parts[0]), let height = Int(parts[1]) else { return nil }
            return Variant(width: width, height: height, url: url)
        }
        .sorted { ($0.width, $0.height) < ($1.width, $1.height) }
    }

    private static func anyURL(_ urls: [String: String]) -> String? {
        urls.min(by: { $0.key < $1.key })?.value
    }
}
