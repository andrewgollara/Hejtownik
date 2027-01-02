import PhotosUI
import SwiftUI

public struct PostDetailView: View {
    @State private var model: PostDetailModel
    private let onOpenPost: (String) -> Void
    private let onRequireLogin: () -> Void
    private let onOpenProfile: (String) -> Void
    private let onOpenTag: (String) -> Void
    private let onOpenCommunity: (String) -> Void
    @Environment(\.openURL) private var openURL
    @Environment(\.dismiss) private var dismiss
    @State private var confirmingDelete = false
    @State private var commentToDelete: CommentNode?
    @State private var pickedItems: [PhotosPickerItem] = []

    public init(
        model: PostDetailModel,
        onOpenPost: @escaping (String) -> Void,
        onRequireLogin: @escaping () -> Void,
        onOpenProfile: @escaping (String) -> Void = { _ in },
        onOpenTag: @escaping (String) -> Void = { _ in },
        onOpenCommunity: @escaping (String) -> Void = { _ in }
    ) {
        _model = State(initialValue: model)
        self.onOpenPost = onOpenPost
        self.onRequireLogin = onRequireLogin
        self.onOpenProfile = onOpenProfile
        self.onOpenTag = onOpenTag
        self.onOpenCommunity = onOpenCommunity
    }

    public var body: some View {
        content
            .background(HejtoTheme.screenBackground)
            .navigationTitle("Wpis")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { toolbarContent }
            .safeAreaInset(edge: .bottom) { composeBar }
            .sheet(isPresented: Binding(get: { model.postEditor != nil }, set: { if !$0 { model.postEditor = nil } })) {
                PostEditorSheet(model: model)
            }
            .confirmationDialog("Usunąć wpis?", isPresented: $confirmingDelete, titleVisibility: .visible) {
                Button("Usuń wpis", role: .destructive) { model.deletePost() }
            }
            .confirmationDialog("Usunąć komentarz?", isPresented: Binding(get: { commentToDelete != nil }, set: { if !$0 { commentToDelete = nil } }), titleVisibility: .visible) {
                Button("Usuń komentarz", role: .destructive) {
                    if let comment = commentToDelete { model.deleteComment(comment) }
                    commentToDelete = nil
                }
            }
            .onChange(of: model.postDeleted) { _, deleted in
                if deleted { dismiss() }
            }
            .onChange(of: pickedItems) { _, items in
                guard !items.isEmpty else { return }
                pickedItems = []
                Task { await PhotoImport.load(items) { model.addCommentImage($0) } }
            }
            .task { model.start() }
    }

    @ViewBuilder private var content: some View {
        switch model.loadState {
        case .loading:
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .accessibilityLabel("Wczytywanie…")
        case .error(let error):
            ScrollView {
                ErrorStateView(message: error.message, onRetry: { model.retry() })
                    .padding(.top, 48)
            }
        case .content:
            if let post = model.post {
                page(for: post)
            }
        }
    }

    private func page(for post: PostSummary) -> some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 16) {
                PostHeader(
                    post: post,
                    timeLabel: model.timeLabel ?? "",
                    onToggleLike: { wantsLiked in
                        model.toggleLike(wantsLiked: wantsLiked, onRequireLogin: onRequireLogin)
                    },
                    onOpenAuthor: { onOpenProfile(post.author.username) },
                    onOpenCommunity: { slug in onOpenCommunity(slug) }
                )
                if let reason = model.maskReason {
                    MaskedCardBody(reason: reason, onReveal: { model.reveal() })
                } else {
                    PostBody(
                        post: post,
                        onLink: handle,
                        onTag: onOpenTag,
                        onVote: { option in model.votePoll(option: option, onRequireLogin: onRequireLogin) }
                    )
                }
                Text(model.commentsLabel)
                    .font(.headline)
                    .padding(.top, 8)
                    .accessibilityAddTraits(.isHeader)
                ForEach(model.commentRows) { row in
                    CommentRowView(
                        row: row,
                        timeLabel: model.timeLabel(for: row.node),
                        onToggleCollapse: { model.toggleCollapsed(row.node.uuid) },
                        isOwn: model.isOwn(row.node.author),
                        canReply: model.canComment,
                        onToggleLike: { model.toggleCommentLike(row.node, onRequireLogin: onRequireLogin) },
                        onReply: { startReply(to: row.node) },
                        onEdit: { model.startEdit(of: row.node) },
                        onDelete: { commentToDelete = row.node },
                        onLink: handle,
                        onOpenAuthor: { onOpenProfile(row.node.author.username) }
                    )
                    .onAppear {
                        if row.id == model.commentRows.last?.id { model.loadMoreComments() }
                    }
                }
                CommentsFooter(
                    loading: model.commentsLoading,
                    error: model.commentsError,
                    endReached: model.commentsEndReached,
                    isEmpty: model.commentRows.isEmpty,
                    onRetry: { model.retry() }
                )
            }
            .padding(.horizontal, HejtoTheme.sideMargin)
            .padding(.vertical, 8)
        }
        .scrollEdgeEffectStyle(.soft, for: .top)
    }

    @ToolbarContentBuilder private var toolbarContent: some ToolbarContent {
        ToolbarItemGroup(placement: .topBarTrailing) {
            if let post = model.post {
                Button {
                    model.toggleFavorite(onRequireLogin: onRequireLogin)
                } label: {
                    Image(systemName: post.isFavorited ? "bookmark.fill" : "bookmark")
                }
                .accessibilityLabel("Zapisz wpis")
                .accessibilityValue(post.isFavorited ? "zapisany" : "niezapisany")
                Button {
                    model.toggleFollow(onRequireLogin: onRequireLogin)
                } label: {
                    Image(systemName: post.isFollowed ? "bell.fill" : "bell")
                }
                .accessibilityLabel("Obserwuj wpis")
                .accessibilityValue(post.isFollowed ? "obserwowany" : "nieobserwowany")
                if model.isOwnPost {
                    Menu {
                        Button("Edytuj wpis", systemImage: "pencil") { model.startPostEdit() }
                        Button("Usuń wpis", systemImage: "trash", role: .destructive) { confirmingDelete = true }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("Moje opcje wpisu")
                }
            }
            orderingMenu
        }
    }

    private func startReply(to comment: CommentNode) {
        guard model.isLoggedIn else {
            onRequireLogin()
            return
        }
        model.startReply(to: comment)
    }

    @ViewBuilder private var composeBar: some View {
        if model.loadState == .content, model.canComment {
            VStack(alignment: .leading, spacing: 6) {
                if let error = model.actionError {
                    Text(error.message)
                        .font(.footnote)
                        .foregroundStyle(.red)
                }
                if let target = model.replyTarget ?? model.editingComment {
                    HStack {
                        Text(model.editingComment != nil ? "Edytujesz komentarz" : "Odpowiedź dla \(target.author.username)")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                        Spacer()
                        Button("Anuluj") { model.cancelCompose() }
                            .font(.footnote)
                    }
                }
                if model.isLoggedIn {
                    if !model.commentImages.isEmpty {
                        PickedImagesStrip(images: model.commentImages, onRemove: { model.removeCommentImage(at: $0) })
                    }
                    HStack(alignment: .bottom, spacing: 8) {
                        if model.canAttachImage {
                            PhotosPicker(
                                selection: $pickedItems,
                                maxSelectionCount: max(1, PostDetailModel.maxCommentImages - model.commentImages.count),
                                matching: .images
                            ) {
                                Image(systemName: "photo")
                                    .frame(width: HejtoTheme.minTapTarget, height: HejtoTheme.minTapTarget)
                            }
                            .accessibilityLabel("Dodaj zdjęcie")
                        }
                        TextField("Napisz komentarz", text: Bindable(model).draft, axis: .vertical)
                            .lineLimit(1...5)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(HejtoTheme.subtleFill, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        Button {
                            model.submit(onRequireLogin: onRequireLogin)
                        } label: {
                            if model.sending {
                                ProgressView()
                            } else {
                                Image(systemName: "paperplane.fill")
                            }
                        }
                        .buttonStyle(.glassProminent)
                        .disabled(!model.canSend)
                        .accessibilityLabel("Wyślij komentarz")
                    }
                } else {
                    Button("Zaloguj się, żeby komentować", action: onRequireLogin)
                        .buttonStyle(.glass)
                        .frame(maxWidth: .infinity)
                }
            }
            .padding(.horizontal, HejtoTheme.sideMargin)
            .padding(.vertical, 8)
            .background(.bar)
        }
    }

    private var orderingMenu: some View {
        Menu {
            Picker("Kolejność komentarzy", selection: Binding(get: { model.ordering }, set: { model.setOrdering($0) })) {
                ForEach(CommentOrdering.allCases, id: \.self) { ordering in
                    Text(ordering.title).tag(ordering)
                }
            }
        } label: {
            Image(systemName: "arrow.up.arrow.down")
        }
        .accessibilityLabel("Kolejność komentarzy")
    }

    private func handle(_ link: HejtoLink) {
        switch LinkRouter.action(for: link) {
        case .openPost(let slug):
            onOpenPost(slug)
        case .openProfile(let username):
            onOpenProfile(username)
        case .openTag(let name):
            onOpenTag(name)
        case .openExternal(let url):
            openURL(url)
        case .ignore:
            break
        }
    }
}

struct PostHeader: View {
    let post: PostSummary
    let timeLabel: String
    let onToggleLike: (Bool) -> Void
    let onOpenAuthor: () -> Void
    let onOpenCommunity: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 10) {
                Button(action: onOpenAuthor) {
                    AvatarView(
                        urlString: PostCardMapper.httpsURL(ImageVariants.best(in: post.author.avatarURLs, minWidth: 128)),
                        name: post.author.username,
                        size: 40
                    )
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Profil: \(post.author.username)")
                VStack(alignment: .leading, spacing: 2) {
                    Button(action: onOpenAuthor) {
                        Text(post.author.username)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(.primary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Profil: \(post.author.username)")
                    if let name = post.communityName, let slug = post.communitySlug {
                        Button(name) { onOpenCommunity(slug) }
                            .font(.caption.weight(.semibold))
                            .accessibilityLabel("Społeczność: \(name)")
                    } else if let name = post.communityName {
                        Text(name)
                            .font(.caption)
                            .foregroundStyle(.secondary)
                    }
                    Text(timeLabel)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
            }
            if !post.title.isEmpty {
                Text(TextCleanup.cleanExcerpt(post.title))
                    .font(.title2.bold())
                    .fixedSize(horizontal: false, vertical: true)
            }
            HStack(spacing: 4) {
                LikeButton(liked: post.isLiked, count: post.numLikes, enabled: post.likesEnabled, onToggle: onToggleLike)
                Label(CompactCount.format(post.numComments), systemImage: "bubble.right")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.secondary)
                    .padding(.horizontal, 12)
                    .accessibilityLabel(PolishPlural.comments(post.numComments))
                Spacer()
            }
        }
    }
}

struct PostBody: View {
    let post: PostSummary
    let onLink: (HejtoLink) -> Void
    let onTag: (String) -> Void
    let onVote: (Int) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            let text = post.content.isEmpty ? post.contentPlain : post.content
            if !text.isEmpty {
                HejtoMarkdownText(text, onLink: onLink)
                    .font(.body)
            }
            ForEach(Array(post.images.filter { !$0.isVideo }.enumerated()), id: \.offset) { _, image in
                if let urlString = PostCardMapper.httpsURL(ImageVariants.largest(in: image.urls)), let url = URL(string: urlString) {
                    AsyncImage(url: url, transaction: Transaction(animation: .easeIn(duration: 0.2))) { phase in
                        if let loaded = phase.image {
                            loaded.resizable().scaledToFit()
                        } else {
                            Rectangle()
                                .fill(HejtoTheme.subtleFill)
                                .aspectRatio(4.0 / 3.0, contentMode: .fit)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .clipShape(RoundedRectangle(cornerRadius: HejtoTheme.imageCornerRadius, style: .continuous))
                    .accessibilityLabel("Obraz wpisu")
                }
            }
            if let host = PostCardMapper.linkHost(of: post), let link = post.link {
                Button {
                    onLink(.external(link))
                } label: {
                    Label("Otwórz: \(host)", systemImage: "link")
                        .font(.subheadline.weight(.medium))
                }
                .buttonStyle(.glass)
            }
            if post.kind == .offer, let price = PostCardMapper.price(of: post) {
                PriceRow(price: price)
            }
            if let poll = post.poll {
                PollView(poll: poll, onVote: onVote)
            }
            if !post.tags.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(post.tags, id: \.self) { tag in
                            TagChip(tag: tag) { onTag(tag) }
                        }
                    }
                }
            }
        }
    }
}

struct CommentsFooter: View {
    let loading: Bool
    let error: AppError?
    let endReached: Bool
    let isEmpty: Bool
    let onRetry: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            if loading {
                ProgressView()
                    .accessibilityLabel("Wczytywanie komentarzy")
            } else if let error {
                Text(error.message)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                Button("Spróbuj ponownie", action: onRetry)
                    .buttonStyle(.glass)
                    .controlSize(.small)
            } else if endReached && isEmpty {
                Text("Brak komentarzy. Bądź pierwszy.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 16)
    }
}

struct PostEditorSheet: View {
    let model: PostDetailModel
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                if model.postEditor?.isLink == true {
                    Section {
                        TextField("Tytuł", text: Binding(get: { model.postEditor?.title ?? "" }, set: { model.postEditor?.title = $0 }))
                    }
                }
                Section {
                    TextEditor(text: Binding(get: { model.postEditor?.text ?? "" }, set: { model.postEditor?.text = $0 }))
                        .frame(minHeight: 200)
                        .accessibilityLabel("Treść wpisu")
                }
                if let error = model.actionError {
                    Section { Text(error.message).font(.footnote).foregroundStyle(.red) }
                }
            }
            .navigationTitle("Edytuj wpis")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Anuluj") { model.postEditor = nil; dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Zapisz") { model.savePostEdit() }
                        .disabled(model.sending || (model.postEditor?.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ?? true))
                }
            }
        }
    }
}
