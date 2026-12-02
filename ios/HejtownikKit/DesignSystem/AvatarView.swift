import SwiftUI

public struct AvatarView: View {
    private let urlString: String?
    private let name: String
    private let size: CGFloat

    public init(urlString: String?, name: String, size: CGFloat = 36) {
        self.urlString = urlString
        self.name = name
        self.size = size
    }

    public var body: some View {
        ZStack {
            initials
            if let urlString, let url = URL(string: urlString) {
                AsyncImage(url: url, transaction: Transaction(animation: .easeIn(duration: 0.2))) { phase in
                    if let image = phase.image {
                        image.resizable().scaledToFill()
                    } else {
                        Color.clear
                    }
                }
            }
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
        .accessibilityLabel("Awatar użytkownika \(name)")
    }

    private var initials: some View {
        ZStack {
            Circle().fill(HejtoTheme.brand.opacity(0.18))
            Text(Initials.of(name))
                .font(.system(size: size * 0.4, weight: .semibold, design: .rounded))
                .foregroundStyle(HejtoTheme.brand)
                .minimumScaleFactor(0.6)
        }
    }
}
