import Foundation

public enum HejtoMarkdown {
    public static let baseURL = URL(string: "https://www.hejto.pl")

    public static func render(_ markdown: String) -> AttributedString {
        let clean = TextCleanup.stripInvisibleChars(markdown)
        let options = AttributedString.MarkdownParsingOptions(
            allowsExtendedAttributes: false,
            interpretedSyntax: .inlineOnlyPreservingWhitespace,
            failurePolicy: .returnPartiallyParsedIfPossible,
            languageCode: "pl"
        )
        if let parsed = try? AttributedString(markdown: clean, options: options, baseURL: baseURL) {
            return parsed
        }
        return AttributedString(clean)
    }

    public static func links(in text: AttributedString) -> [URL] {
        var result: [URL] = []
        for run in text.runs {
            if let url = run.link { result.append(url) }
        }
        return result
    }
}
