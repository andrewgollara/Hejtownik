import SwiftUI

public struct TagChip: View {
    private let tag: String
    private let action: () -> Void

    public init(tag: String, action: @escaping () -> Void) {
        self.tag = tag
        self.action = action
    }

    public var body: some View {
        Button(action: action) {
            Text("#\(tag)")
                .font(.footnote.weight(.medium))
                .lineLimit(1)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .background(HejtoTheme.brand.opacity(0.12), in: Capsule())
                .foregroundStyle(HejtoTheme.brand)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Filtruj po tagu #\(tag)")
    }
}
