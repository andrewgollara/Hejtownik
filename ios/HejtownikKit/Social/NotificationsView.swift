import SwiftUI

public struct NotificationsView: View {
    @State private var model: NotificationsModel
    private let onShowLogin: () -> Void
    private let onOpenPost: (String) -> Void
    private let onOpenProfile: (String) -> Void

    public init(
        model: NotificationsModel,
        onShowLogin: @escaping () -> Void,
        onOpenPost: @escaping (String) -> Void = { _ in },
        onOpenProfile: @escaping (String) -> Void = { _ in }
    ) {
        _model = State(initialValue: model)
        self.onShowLogin = onShowLogin
        self.onOpenPost = onOpenPost
        self.onOpenProfile = onOpenProfile
    }

    public var body: some View {
        content
            .background(HejtoTheme.screenBackground)
            .navigationTitle("Powiadomienia")
            .toolbar {
                if model.isLoggedIn {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button {
                            model.markAllRead()
                        } label: {
                            Image(systemName: "checkmark.circle")
                        }
                        .disabled(model.unreadCount == 0)
                        .accessibilityLabel("Oznacz wszystkie jako przeczytane")
                    }
                }
            }
            .task { model.refresh() }
    }

    @ViewBuilder private var content: some View {
        if !model.isLoggedIn {
            VStack(spacing: 16) {
                Text("Zaloguj się, żeby zobaczyć powiadomienia.")
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                Button("Zaloguj się", action: onShowLogin)
                    .buttonStyle(.glassProminent)
            }
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        } else {
            switch model.state {
            case .idle, .loading:
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                    .accessibilityLabel("Wczytywanie powiadomień")
            case .failed(let error):
                ScrollView {
                    ErrorStateView(message: error.message, onRetry: { model.refresh() })
                        .padding(.top, 48)
                }
            case .loaded:
                if model.items.isEmpty {
                    Text("Brak powiadomień.")
                        .foregroundStyle(.secondary)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    list
                }
            }
        }
    }

    private var list: some View {
        List {
            ForEach(model.items) { item in
                row(for: item)
                    .listRowBackground(item.isRead ? HejtoTheme.cardBackground : HejtoTheme.brand.opacity(0.10))
                    .onAppear {
                        if item.id == model.items.last?.id { model.loadNext() }
                    }
            }
            if model.appending {
                ProgressView().frame(maxWidth: .infinity)
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .refreshable { model.refresh(); await model.task?.value }
    }

    @ViewBuilder private func row(for item: NotificationItem) -> some View {
        let label = NotificationRow(item: item, timeLabel: model.timeLabel(for: item))
        switch NotificationTarget.of(item) {
        case .post(let slug):
            Button { onOpenPost(slug) } label: { label }
                .buttonStyle(.plain)
                .accessibilityHint("Otwiera wpis")
        case .profile(let username):
            Button { onOpenProfile(username) } label: { label }
                .buttonStyle(.plain)
                .accessibilityHint("Otwiera profil")
        case nil:
            label
        }
    }
}

struct NotificationRow: View {
    let item: NotificationItem
    let timeLabel: String

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            AvatarView(
                urlString: PostCardMapper.httpsURL(ImageVariants.best(in: item.senderAvatarURLs, minWidth: 96)),
                name: item.senderName ?? "?",
                size: 36
            )
            VStack(alignment: .leading, spacing: 4) {
                Text(NotificationText.sentence(for: item))
                    .font(.subheadline.weight(item.isRead ? .regular : .semibold))
                if !item.excerpt.isEmpty {
                    Text(TextCleanup.cleanExcerpt(item.excerpt))
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                        .lineLimit(3)
                }
                Text(timeLabel)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityValue(item.isRead ? "przeczytane" : "nieprzeczytane")
    }
}
