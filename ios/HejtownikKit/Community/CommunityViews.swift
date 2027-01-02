import SwiftUI

public struct CommunitiesView: View {
    @State private var model: CommunitiesModel
    private let onOpenCommunity: (String) -> Void

    public init(model: CommunitiesModel, onOpenCommunity: @escaping (String) -> Void) {
        _model = State(initialValue: model)
        self.onOpenCommunity = onOpenCommunity
    }

    public var body: some View {
        @Bindable var bindable = model
        List {
            switch model.state {
            case .idle, .loading:
                Section { ProgressView().frame(maxWidth: .infinity) }
            case .failed(let error):
                Section {
                    Text(error.message)
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                    Button("Spróbuj ponownie") { model.load() }
                }
            case .loaded:
                if model.items.isEmpty {
                    Section { Text("Nic nie znaleziono.").foregroundStyle(.secondary) }
                } else {
                    Section {
                        ForEach(model.items) { community in
                            Button { onOpenCommunity(community.slug) } label: {
                                HStack {
                                    Text(community.name).foregroundStyle(.primary)
                                    Spacer()
                                    Image(systemName: "chevron.right")
                                        .imageScale(.small)
                                        .foregroundStyle(.tertiary)
                                }
                            }
                            .onAppear {
                                if community.id == model.items.last?.id { model.loadNext() }
                            }
                        }
                        if model.appending {
                            ProgressView().frame(maxWidth: .infinity)
                        }
                    }
                }
            }
        }
        .listStyle(.insetGrouped)
        .scrollContentBackground(.hidden)
        .background(HejtoTheme.screenBackground)
        .searchable(text: $bindable.query, prompt: "Szukaj społeczności")
        .onSubmit(of: .search) { model.load() }
        .onChange(of: model.query) { _, text in
            if text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty { model.load() }
        }
        .navigationTitle("Społeczności")
        .navigationBarTitleDisplayMode(.inline)
        .task { if model.state == .idle { model.load() } }
    }
}

public struct CommunityView: View {
    @State private var model: CommunityModel
    private let feedModel: FeedModel
    private let onOpenPost: (PostSummary) -> Void
    private let onOpenAuthor: (String) -> Void
    private let onRequireLogin: () -> Void

    public init(
        model: CommunityModel,
        feedModel: FeedModel,
        onOpenPost: @escaping (PostSummary) -> Void,
        onOpenAuthor: @escaping (String) -> Void,
        onRequireLogin: @escaping () -> Void
    ) {
        _model = State(initialValue: model)
        self.feedModel = feedModel
        self.onOpenPost = onOpenPost
        self.onOpenAuthor = onOpenAuthor
        self.onRequireLogin = onRequireLogin
    }

    public var body: some View {
        FeedView(
            model: feedModel,
            onOpenPost: onOpenPost,
            onRequireLogin: onRequireLogin,
            title: model.info?.name ?? model.slug,
            onOpenAuthor: onOpenAuthor
        )
        .safeAreaInset(edge: .top, spacing: 0) { header }
        .navigationBarTitleDisplayMode(.inline)
        .task { if model.state == .idle { model.load() } }
    }

    @ViewBuilder private var header: some View {
        if let info = model.info {
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("\(PolishPlural.members(info.numMembers)) · \(PolishPlural.posts(info.numPosts))")
                            .font(.caption)
                            .foregroundStyle(.secondary)
                        if let about = info.description {
                            Text(about)
                                .font(.footnote)
                                .lineLimit(2)
                        }
                    }
                    Spacer(minLength: 8)
                    Group {
                        if info.isMember {
                            Button("Należysz") { model.toggleMember(onRequireLogin: onRequireLogin) }
                                .buttonStyle(.glass)
                        } else {
                            Button("Dołącz") { model.toggleMember(onRequireLogin: onRequireLogin) }
                                .buttonStyle(.glassProminent)
                        }
                    }
                    .controlSize(.small)
                    .accessibilityLabel(info.isMember ? "Opuść społeczność" : "Dołącz do społeczności")
                }
                if let error = model.actionError {
                    Text(error.message)
                        .font(.footnote)
                        .foregroundStyle(.red)
                }
            }
            .padding(.horizontal, HejtoTheme.sideMargin)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.bar)
        }
    }
}
