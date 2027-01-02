import SwiftUI

public struct PostCard: View {
    private let model: PostCardModel
    private let onOpen: () -> Void
    private let onToggleLike: (Bool) -> Void
    private let onTagTap: (String) -> Void
    private let onReveal: () -> Void
    private let onAuthorTap: () -> Void

    public init(
        model: PostCardModel,
        onOpen: @escaping () -> Void,
        onToggleLike: @escaping (Bool) -> Void,
        onTagTap: @escaping (String) -> Void,
        onReveal: @escaping () -> Void,
        onAuthorTap: @escaping () -> Void = {}
    ) {
        self.model = model
        self.onOpen = onOpen
        self.onToggleLike = onToggleLike
        self.onTagTap = onTagTap
        self.onReveal = onReveal
        self.onAuthorTap = onAuthorTap
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            header
            Text(model.title)
                .font(.headline)
                .lineLimit(model.titleMaxLines)
                .fixedSize(horizontal: false, vertical: true)
            if let reason = model.maskReason {
                MaskedCardBody(reason: reason, onReveal: onReveal)
            } else {
                content
            }
            if !model.tags.isEmpty {
                tags
            }
            footer
        }
        .padding(14)
        .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: HejtoTheme.cardCornerRadius, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: HejtoTheme.cardCornerRadius, style: .continuous))
        .onTapGesture(perform: onOpen)
        .accessibilityElement(children: .contain)
        .accessibilityAction(named: Text("Otwórz wpis"), onOpen)
    }

    private var header: some View {
        HStack(alignment: .center, spacing: 10) {
            Button(action: onAuthorTap) {
                HStack(alignment: .center, spacing: 10) {
                    AvatarView(urlString: model.authorAvatarURL, name: model.authorName, size: 36)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(model.authorName)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                            .lineLimit(1)
                        Text(meta)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                            .lineLimit(1)
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Profil: \(model.authorName)")
            Spacer(minLength: 8)
            if model.kind == .article {
                Text("Artykuł")
                    .font(.caption2.weight(.semibold))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(HejtoTheme.subtleFill, in: Capsule())
            }
        }
    }

    private var meta: String {
        [model.communityName, model.timeLabel].compactMap { $0 }.joined(separator: " · ")
    }

    @ViewBuilder private var content: some View {
        if !model.excerpt.isEmpty {
            Text(model.excerpt)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .lineLimit(5)
                .fixedSize(horizontal: false, vertical: true)
        }
        if let imageURL = model.imageURL, let url = URL(string: imageURL) {
            AsyncImage(url: url, transaction: Transaction(animation: .easeIn(duration: 0.2))) { phase in
                if let image = phase.image {
                    image.resizable().scaledToFill()
                } else {
                    Rectangle().fill(HejtoTheme.subtleFill)
                }
            }
            .aspectRatio(16.0 / 10.0, contentMode: .fit)
            .frame(maxWidth: .infinity)
            .clipShape(RoundedRectangle(cornerRadius: HejtoTheme.imageCornerRadius, style: .continuous))
            .accessibilityLabel("Obraz wpisu")
        }
        if let host = model.linkHost {
            Label("Link: \(host)", systemImage: "link")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
        if let price = model.price {
            PriceRow(price: price)
        }
    }

    private var tags: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(model.tags, id: \.self) { tag in
                    TagChip(tag: tag) { onTagTap(tag) }
                }
            }
        }
    }

    private var footer: some View {
        HStack(spacing: 4) {
            LikeButton(liked: model.liked, count: model.likeCount, enabled: model.likesEnabled, onToggle: onToggleLike)
            Label(CompactCount.format(model.commentCount), systemImage: "bubble.right")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.secondary)
                .padding(.horizontal, 12)
                .accessibilityLabel(PolishPlural.comments(model.commentCount))
            Spacer()
        }
    }
}

struct PriceRow: View {
    let price: PriceModel

    var body: some View {
        HStack(spacing: 10) {
            if let sale = price.sale {
                Text(sale)
                    .font(.headline)
                    .foregroundStyle(HejtoTheme.brand)
            }
            if let regular = price.regular {
                Text(regular)
                    .font(.subheadline)
                    .strikethrough()
                    .foregroundStyle(.secondary)
                    .accessibilityLabel("Wcześniej \(regular)")
            }
            if let coupon = price.coupon {
                Text("Kod: \(coupon)")
                    .font(.footnote.weight(.semibold))
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(HejtoTheme.subtleFill, in: RoundedRectangle(cornerRadius: 6, style: .continuous))
                    .accessibilityLabel("Kod rabatowy: \(coupon)")
            }
        }
    }
}

struct MaskedCardBody: View {
    let reason: String
    let onReveal: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "eye.slash")
                .imageScale(.large)
                .foregroundStyle(.secondary)
            VStack(alignment: .leading, spacing: 2) {
                Text(reason)
                    .font(.subheadline.weight(.semibold))
                Text("Ukryte, dopóki nie klikniesz.")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 8)
            Button("Pokaż", action: onReveal)
                .buttonStyle(.glassProminent)
                .tint(HejtoTheme.brand)
                .controlSize(.small)
                .accessibilityLabel("Pokaż: \(reason)")
        }
        .padding(12)
        .frame(maxWidth: .infinity)
        .background(HejtoTheme.subtleFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
