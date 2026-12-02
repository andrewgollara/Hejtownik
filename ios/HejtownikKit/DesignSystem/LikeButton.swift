import SwiftUI

public struct LikeButton: View {
    private let liked: Bool
    private let count: Int
    private let enabled: Bool
    private let onToggle: (Bool) -> Void
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    public init(liked: Bool, count: Int, enabled: Bool = true, onToggle: @escaping (Bool) -> Void) {
        self.liked = liked
        self.count = count
        self.enabled = enabled
        self.onToggle = onToggle
    }

    public var body: some View {
        Button {
            onToggle(!liked)
        } label: {
            HStack(spacing: 6) {
                heart
                Text(CompactCount.format(count))
                    .font(.subheadline.weight(.semibold))
                    .monospacedDigit()
                    .contentTransition(.numericText(value: Double(count)))
            }
            .foregroundStyle(liked ? HejtoTheme.brand : Color.secondary)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .frame(minHeight: HejtoTheme.minTapTarget)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .animation(reduceMotion ? nil : .spring(response: 0.3, dampingFraction: 0.55), value: count)
        .sensoryFeedback(liked ? .impact(weight: .medium, intensity: 0.8) : .selection, trigger: liked)
        .accessibilityLabel(liked ? "Cofnij polubienie" : "Polub")
        .accessibilityValue(liked ? "Polubione, \(PolishPlural.likes(count))" : "Niepolubione, \(PolishPlural.likes(count))")
    }

    @ViewBuilder private var heart: some View {
        let icon = Image(systemName: liked ? "heart.fill" : "heart")
            .font(.body.weight(.semibold))
            .imageScale(.large)
        if reduceMotion {
            icon
        } else {
            icon.symbolEffect(.bounce, value: liked)
        }
    }
}
