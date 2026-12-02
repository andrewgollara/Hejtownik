import SwiftUI

public struct PostCardSkeleton: View {
    public init() {}

    public var body: some View {
        PostCard(model: .placeholder, onOpen: {}, onToggleLike: { _ in }, onTagTap: { _ in }, onReveal: {})
            .redacted(reason: .placeholder)
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}
