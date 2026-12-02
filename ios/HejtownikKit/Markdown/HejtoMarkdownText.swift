import SwiftUI

public struct HejtoMarkdownText: View {
    private let markdown: String
    private let onLink: (HejtoLink) -> Void

    public init(_ markdown: String, onLink: @escaping (HejtoLink) -> Void) {
        self.markdown = markdown
        self.onLink = onLink
    }

    public var body: some View {
        Text(HejtoMarkdown.render(markdown))
            .tint(HejtoTheme.brand)
            .environment(\.openURL, OpenURLAction { url in
                onLink(HejtoLinkClassifier.classify(url.absoluteString))
                return .handled
            })
    }
}
