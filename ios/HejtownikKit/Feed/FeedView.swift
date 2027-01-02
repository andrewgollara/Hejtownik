import SwiftUI

public struct FeedView: View {
    @State private var model: FeedModel
    private let onOpenPost: (PostSummary) -> Void
    private let onRequireLogin: () -> Void
    private let transitionNamespace: Namespace.ID?
    private let title: String
    private let onOpenAuthor: (String) -> Void
    @Environment(\.scenePhase) private var scenePhase

    public init(
        model: FeedModel,
        onOpenPost: @escaping (PostSummary) -> Void,
        onRequireLogin: @escaping () -> Void,
        transitionNamespace: Namespace.ID? = nil,
        title: String = "Główna",
        onOpenAuthor: @escaping (String) -> Void = { _ in }
    ) {
        _model = State(initialValue: model)
        self.onOpenPost = onOpenPost
        self.onRequireLogin = onRequireLogin
        self.transitionNamespace = transitionNamespace
        self.title = title
        self.onOpenAuthor = onOpenAuthor
    }

    @ViewBuilder private func cardSource(_ card: PostCard, id: String) -> some View {
        if let namespace = transitionNamespace {
            card.matchedTransitionSource(id: id, in: namespace)
        } else {
            card
        }
    }

    public var body: some View {
        content
            .background(HejtoTheme.screenBackground)
            .safeAreaInset(edge: .top) {
                FeedFilterBar(
                    sorting: model.sorting,
                    period: model.period,
                    showsPeriod: model.showsPeriod,
                    tags: model.tags,
                    onSorting: { model.setSorting($0) },
                    onPeriod: { model.setPeriod($0) },
                    onClearTags: { model.clearTags() }
                )
            }
            .navigationTitle(title)
            .task { model.start() }
            .onChange(of: scenePhase) { _, phase in
                if phase == .active { model.relabel() }
            }
    }

    @ViewBuilder private var content: some View {
        switch model.loadState {
        case .initial:
            ScrollView {
                LazyVStack(spacing: HejtoTheme.cardSpacing) {
                    ForEach(0..<4, id: \.self) { _ in
                        PostCardSkeleton()
                    }
                }
                .padding(.horizontal, HejtoTheme.sideMargin)
                .padding(.vertical, 8)
            }
            .accessibilityLabel("Wczytywanie wpisów")
        case .empty:
            ScrollView {
                EmptyStateView(title: "Nic tu nie ma", message: "Zmień filtry albo odśwież, żeby zobaczyć wpisy.")
                    .padding(.top, 48)
            }
            .refreshable { await model.refresh() }
        case .error(let error):
            ScrollView {
                ErrorStateView(message: error.message, onRetry: { model.retry() })
                    .padding(.top, 48)
            }
            .refreshable { await model.refresh() }
        case .content:
            list
        }
    }

    private var list: some View {
        ScrollView {
            LazyVStack(spacing: HejtoTheme.cardSpacing) {
                if model.refreshError != nil {
                    RefreshFailedBanner(onRetry: { model.retry() })
                }
                ForEach(model.items) { item in
                    cardSource(
                        PostCard(
                            model: item.card,
                            onOpen: { onOpenPost(item.post) },
                            onToggleLike: { wantsLiked in
                                model.toggleLike(slug: item.slug, wantsLiked: wantsLiked, onRequireLogin: onRequireLogin)
                            },
                            onTagTap: { tag in model.filterByTag(tag) },
                            onReveal: { model.reveal(slug: item.slug) },
                            onAuthorTap: { onOpenAuthor(item.post.author.username) }
                        ),
                        id: item.slug
                    )
                    .onAppear {
                        if item.slug == model.items.suffix(3).first?.slug { model.loadNext() }
                    }
                }
                FeedFooter(appending: model.appending, appendError: model.appendError, endReached: model.endReached, onRetry: { model.retry() })
            }
            .padding(.horizontal, HejtoTheme.sideMargin)
            .padding(.vertical, 8)
        }
        .refreshable { await model.refresh() }
        .scrollEdgeEffectStyle(.soft, for: .top)
    }
}

struct RefreshFailedBanner: View {
    let onRetry: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Text("Nie udało się odświeżyć.")
                .font(.footnote)
            Spacer()
            Button("Spróbuj ponownie", action: onRetry)
                .buttonStyle(.glass)
                .controlSize(.small)
        }
        .padding(12)
        .background(HejtoTheme.subtleFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

struct FeedFooter: View {
    let appending: Bool
    let appendError: AppError?
    let endReached: Bool
    let onRetry: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            if appending {
                ProgressView()
                    .accessibilityLabel("Wczytywanie wpisów")
            } else if let appendError {
                Text(appendError.message)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                Button("Spróbuj ponownie", action: onRetry)
                    .buttonStyle(.glass)
                    .controlSize(.small)
            } else if endReached {
                Text("To już wszystko")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 16)
    }
}
