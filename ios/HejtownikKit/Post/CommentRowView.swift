import SwiftUI

struct CommentRowView: View {
    let row: CommentRow
    let timeLabel: String
    let onToggleCollapse: () -> Void
    let isOwn: Bool
    let canReply: Bool
    let onToggleLike: () -> Void
    let onReply: () -> Void
    let onEdit: () -> Void
    let onDelete: () -> Void
    let onLink: (HejtoLink) -> Void
    var onOpenAuthor: () -> Void = {}

    var body: some View {
        HStack(alignment: .top, spacing: 0) {
            ForEach(0..<row.indentLevel, id: \.self) { _ in
                RoundedRectangle(cornerRadius: 1)
                    .fill(HejtoTheme.brand.opacity(0.25))
                    .frame(width: 2)
                    .padding(.trailing, 10)
            }
            VStack(alignment: .leading, spacing: 6) {
                HStack(spacing: 8) {
                    Button(action: onOpenAuthor) {
                        HStack(spacing: 8) {
                            AvatarView(
                                urlString: PostCardMapper.httpsURL(ImageVariants.best(in: row.node.author.avatarURLs, minWidth: 96)),
                                name: row.node.author.username,
                                size: 28
                            )
                            Text(row.node.author.username)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(.primary)
                                .lineLimit(1)
                        }
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Profil: \(row.node.author.username)")
                    Text(timeLabel)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                    Spacer(minLength: 4)
                    if !row.node.replies.isEmpty {
                        Button(action: onToggleCollapse) {
                            Image(systemName: row.isCollapsed ? "chevron.down" : "chevron.up")
                                .imageScale(.small)
                                .frame(width: HejtoTheme.minTapTarget, height: HejtoTheme.minTapTarget)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(row.isCollapsed ? "Rozwiń wątek" : "Zwiń wątek")
                        .accessibilityValue(PolishPlural.replies(row.descendantCount))
                    }
                }
                if row.isCollapsed {
                    Text("Ukryto: \(PolishPlural.replies(row.descendantCount))")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                } else {
                    HejtoMarkdownText(row.node.content.isEmpty ? row.node.contentPlain : row.node.content, onLink: onLink)
                        .font(.subheadline)
                    HStack(spacing: 4) {
                        Button(action: onToggleLike) {
                            HStack(spacing: 4) {
                                Image(systemName: row.node.isLiked ? "heart.fill" : "heart")
                                Text(CompactCount.format(row.node.numLikes))
                            }
                            .frame(minHeight: HejtoTheme.minTapTarget)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(!row.node.likesEnabled)
                        .foregroundStyle(row.node.isLiked ? HejtoTheme.brand : Color.secondary)
                        .accessibilityLabel(PolishPlural.likes(row.node.numLikes))
                        .accessibilityValue(row.node.isLiked ? "polubione" : "niepolubione")
                        if canReply {
                            Button("Odpowiedz", action: onReply)
                                .buttonStyle(.plain)
                                .padding(.leading, 12)
                                .frame(minHeight: HejtoTheme.minTapTarget)
                        }
                        Spacer(minLength: 0)
                        if isOwn {
                            Menu {
                                Button("Edytuj", systemImage: "pencil", action: onEdit)
                                Button("Usuń", systemImage: "trash", role: .destructive, action: onDelete)
                            } label: {
                                Image(systemName: "ellipsis")
                                    .frame(width: HejtoTheme.minTapTarget, height: HejtoTheme.minTapTarget)
                                    .contentShape(Rectangle())
                            }
                            .accessibilityLabel("Moje opcje komentarza")
                        }
                    }
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
            }
        }
        .padding(12)
        .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
