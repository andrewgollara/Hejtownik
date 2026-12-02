import SwiftUI

public struct ProfileView: View {
    @State private var model: ProfileModel
    private let onRequireLogin: () -> Void
    private let onLogout: (() -> Void)?

    public init(model: ProfileModel, onRequireLogin: @escaping () -> Void, onLogout: (() -> Void)? = nil) {
        _model = State(initialValue: model)
        self.onRequireLogin = onRequireLogin
        self.onLogout = onLogout
    }

    public var body: some View {
        content
            .background(HejtoTheme.screenBackground)
            .navigationTitle(model.username)
            .navigationBarTitleDisplayMode(.inline)
            .task { model.load() }
    }

    @ViewBuilder private var content: some View {
        switch model.state {
        case .idle, .loading:
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .accessibilityLabel("Wczytywanie profilu")
        case .failed(let error):
            ScrollView {
                ErrorStateView(message: error.message, onRetry: { model.load() })
                    .padding(.top, 48)
            }
        case .loaded:
            if let profile = model.profile {
                ScrollView {
                    VStack(spacing: 16) {
                        header(profile)
                        stats(profile)
                        if let about = profile.description, !about.isEmpty {
                            Text(about)
                                .font(.body)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(16)
                                .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: HejtoTheme.cardCornerRadius, style: .continuous))
                        }
                        actions
                    }
                    .padding(.horizontal, HejtoTheme.sideMargin)
                    .padding(.vertical, 16)
                }
            }
        }
    }

    private func header(_ profile: ProfileInfo) -> some View {
        VStack(spacing: 8) {
            AvatarView(urlString: PostCardMapper.httpsURL(ImageVariants.best(in: profile.avatarURLs, minWidth: 192)), name: profile.username, size: 88)
            Text(profile.username)
                .font(.title2.bold())
            let line = [profile.rank, profile.city].compactMap { $0 }.joined(separator: " · ")
            if !line.isEmpty {
                Text(line)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            if let since = profile.memberSince {
                Text("Na Hejto od \(RelativeTime.dateLabel(since, calendar: .hejto))")
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func stats(_ profile: ProfileInfo) -> some View {
        HStack(spacing: 0) {
            stat(profile.numPosts, label: "Wpisy")
            stat(profile.numComments, label: "Komentarze")
            stat(profile.numFollows, label: "Obserwujący")
        }
        .padding(.vertical, 12)
        .background(HejtoTheme.cardBackground, in: RoundedRectangle(cornerRadius: HejtoTheme.cardCornerRadius, style: .continuous))
    }

    private func stat(_ value: Int, label: String) -> some View {
        VStack(spacing: 2) {
            Text(CompactCount.format(value))
                .font(.headline)
            Text(label)
                .font(.caption)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder private var actions: some View {
        if let profile = model.profile {
            if model.isSelf, let onLogout {
                Button("Wyloguj się", role: .destructive, action: onLogout)
                    .buttonStyle(.glass)
            } else if !model.isSelf {
                HStack(spacing: 12) {
                    Button(profile.isFollowed ? "Obserwujesz" : "Obserwuj") {
                        model.toggleFollow(onRequireLogin: onRequireLogin)
                    }
                    .buttonStyle(.glassProminent)
                    Button(profile.isBlocked ? "Odblokuj" : "Zablokuj", role: profile.isBlocked ? nil : .destructive) {
                        model.toggleBlock(onRequireLogin: onRequireLogin)
                    }
                    .buttonStyle(.glass)
                }
                if let error = model.actionError {
                    Text(error.message)
                        .font(.footnote)
                        .foregroundStyle(.red)
                }
            }
        }
    }
}
