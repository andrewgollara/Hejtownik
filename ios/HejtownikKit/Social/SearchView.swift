import SwiftUI

public struct SearchView: View {
    @State private var model: SearchModel
    private let onOpenPost: (PostSummary) -> Void
    private let onOpenProfile: (String) -> Void
    private let onRequireLogin: () -> Void
    private let onOpenTag: (String) -> Void

    public init(
        model: SearchModel,
        onOpenPost: @escaping (PostSummary) -> Void,
        onOpenProfile: @escaping (String) -> Void,
        onRequireLogin: @escaping () -> Void,
        onOpenTag: @escaping (String) -> Void = { _ in }
    ) {
        _model = State(initialValue: model)
        self.onOpenPost = onOpenPost
        self.onOpenProfile = onOpenProfile
        self.onRequireLogin = onRequireLogin
        self.onOpenTag = onOpenTag
    }

    public var body: some View {
        @Bindable var bindable = model
        List {
            Section {
                Picker("Szukaj w", selection: $bindable.mode) {
                    ForEach(SearchMode.allCases, id: \.self) { mode in
                        Text(mode.title).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
            }
            results
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(HejtoTheme.screenBackground)
        .searchable(text: $bindable.query, prompt: "Szukaj")
        .onSubmit(of: .search) { model.search() }
        .onChange(of: model.mode) { _, _ in model.search() }
        .navigationTitle("Szukaj")
        .task { if model.mode == .tags { model.search() } }
    }

    @ViewBuilder private var results: some View {
        if model.tooShort {
            Section {
                Text("Wpisz co najmniej dwa znaki i zatwierdź.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        } else {
            switch model.state {
            case .idle:
                EmptyView()
            case .loading:
                Section { ProgressView().frame(maxWidth: .infinity) }
            case .failed(let error):
                Section {
                    Text(error.message)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    Button("Spróbuj ponownie") { model.search() }
                }
            case .loaded:
                if model.isEmptyResult {
                    Section { Text("Nic nie znaleziono.").foregroundStyle(.secondary) }
                } else {
                    Section {
                        switch model.mode {
                        case .posts:
                            ForEach(model.posts) { post in
                                Button { onOpenPost(post) } label: { PostRow(post: post) }
                            }
                        case .users:
                            ForEach(model.users) { user in
                                Button { onOpenProfile(user.username) } label: { UserRow(user: user) }
                            }
                        case .tags:
                            ForEach(model.tags) { tag in
                                TagRow(tag: tag, onOpen: { onOpenTag(tag.name) }) { model.toggleTag(tag, onRequireLogin: onRequireLogin) }
                            }
                        }
                    }
                }
            }
        }
    }
}

struct PostRow: View {
    let post: PostSummary

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(post.title.isEmpty ? TextCleanup.cleanExcerpt(post.excerpt) : TextCleanup.cleanExcerpt(post.title))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.primary)
                .lineLimit(2)
            Text("\(post.author.username) · \(PolishPlural.comments(post.numComments))")
                .font(.caption)
                .foregroundStyle(.secondary)
        }
    }
}

struct UserRow: View {
    let user: ProfileInfo

    var body: some View {
        HStack(spacing: 12) {
            AvatarView(urlString: PostCardMapper.httpsURL(ImageVariants.best(in: user.avatarURLs, minWidth: 96)), name: user.username, size: 36)
            VStack(alignment: .leading, spacing: 2) {
                Text(user.username)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.primary)
                if let rank = user.rank {
                    Text(rank).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
    }
}

struct TagRow: View {
    let tag: TagInfo
    let onOpen: () -> Void
    let onToggle: () -> Void

    var body: some View {
        HStack {
            Button(action: onOpen) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("#\(tag.name)")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.primary)
                    Text(PolishPlural.pick(tag.numPosts, one: "\(tag.numPosts) wpis", few: "\(tag.numPosts) wpisy", many: "\(tag.numPosts) wpisów"))
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Wpisy z tagiem #\(tag.name)")
            Spacer()
            Button(tag.isFollowed ? "Obserwujesz" : "Obserwuj", action: onToggle)
                .buttonStyle(.bordered)
                .controlSize(.small)
        }
    }
}
