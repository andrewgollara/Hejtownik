import SwiftUI

public enum MainTab: Hashable, Sendable {
    case feed, search, notifications, profile
}

struct MainShellView: View {
    let username: String?
    let session: SessionClient
    let posts: PostsClient
    let social: SocialClient
    let appearance: AppearanceModel
    let openPostOnStart: String?
    let onShowLogin: () -> Void
    let onLogout: () -> Void
    @State private var selection: MainTab = .feed
    @Namespace private var zoom
    @State private var composing = false
    @State private var feedPath: [AppRoute] = []
    @State private var searchPath: [AppRoute] = []
    @State private var notificationsPath: [AppRoute] = []
    @State private var profilePath: [AppRoute] = []
    @State private var notificationsModel: NotificationsModel
    @State private var searchModel: SearchModel
    @State private var feedModel: FeedModel

    init(
        username: String?,
        session: SessionClient,
        posts: PostsClient,
        social: SocialClient,
        appearance: AppearanceModel,
        openPostOnStart: String?,
        onShowLogin: @escaping () -> Void,
        onLogout: @escaping () -> Void
    ) {
        self.username = username
        self.session = session
        self.posts = posts
        self.social = social
        self.appearance = appearance
        self.openPostOnStart = openPostOnStart
        self.onShowLogin = onShowLogin
        self.onLogout = onLogout
        _notificationsModel = State(initialValue: NotificationsModel(social: social, session: session))
        _searchModel = State(initialValue: SearchModel(social: social, session: session))
        _feedModel = State(initialValue: FeedModel(posts: posts, session: session, preferences: UserDefaultsFeedPreferencesStore()))
    }

    var body: some View {
        TabView(selection: $selection) {
            Tab("Główna", systemImage: "house", value: MainTab.feed) {
                NavigationStack(path: $feedPath) {
                    FeedView(
                        model: feedModel,
                        onOpenPost: { post in feedPath.append(.post(PostRoute(slug: post.slug, post: post))) },
                        onRequireLogin: onShowLogin,
                        transitionNamespace: zoom,
                        onOpenAuthor: { name in feedPath.append(.profile(name)) }
                    )
                    .toolbar {
                        ToolbarItem(placement: .topBarTrailing) {
                            Button {
                                if session.current.isLoggedIn { composing = true } else { onShowLogin() }
                            } label: {
                                Image(systemName: "square.and.pencil")
                            }
                            .accessibilityLabel("Nowy wpis")
                        }
                    }
                    .sheet(isPresented: $composing) {
                        ComposeView(model: ComposeModel(posts: posts, session: session))
                    }
                    .navigationDestination(for: AppRoute.self) { route in
                        destination(for: route, push: { feedPath.append($0) }, zoomNamespace: zoom)
                    }
                }
                .task {
                    if let slug = openPostOnStart, feedPath.isEmpty {
                        feedPath.append(.post(PostRoute(slug: slug)))
                    }
                }
            }
            Tab("Szukaj", systemImage: "magnifyingglass", value: MainTab.search) {
                NavigationStack(path: $searchPath) {
                    SearchView(
                        model: searchModel,
                        onOpenPost: { post in searchPath.append(.post(PostRoute(slug: post.slug, post: post))) },
                        onOpenProfile: { name in searchPath.append(.profile(name)) },
                        onRequireLogin: onShowLogin,
                        onOpenTag: { name in searchPath.append(.tag(name)) }
                    )
                    .navigationDestination(for: AppRoute.self) { route in
                        destination(for: route, push: { searchPath.append($0) }, zoomNamespace: nil)
                    }
                }
            }
            Tab("Powiadomienia", systemImage: "bell", value: MainTab.notifications) {
                NavigationStack(path: $notificationsPath) {
                    NotificationsView(
                        model: notificationsModel,
                        onShowLogin: onShowLogin,
                        onOpenPost: { slug in notificationsPath.append(.post(PostRoute(slug: slug))) },
                        onOpenProfile: { name in notificationsPath.append(.profile(name)) }
                    )
                    .navigationDestination(for: AppRoute.self) { route in
                        destination(for: route, push: { notificationsPath.append($0) }, zoomNamespace: nil)
                    }
                }
            }
            Tab("Profil", systemImage: "person.crop.circle", value: MainTab.profile) {
                NavigationStack(path: $profilePath) {
                    profileRoot
                        .toolbar {
                            ToolbarItem(placement: .topBarTrailing) {
                                Menu {
                                    Button { profilePath.append(.users) } label: { Label("Użytkownicy", systemImage: "person.2") }
                                    Button { profilePath.append(.communities) } label: { Label("Społeczności", systemImage: "rectangle.3.group") }
                                    Button { profilePath.append(.settings) } label: { Label("Ustawienia", systemImage: "gearshape") }
                                } label: {
                                    Image(systemName: "ellipsis.circle")
                                }
                                .accessibilityLabel("Więcej")
                            }
                        }
                        .navigationDestination(for: AppRoute.self) { route in
                            destination(for: route, push: { profilePath.append($0) }, zoomNamespace: nil)
                        }
                }
            }
        }
        .tabBarMinimizeBehavior(.onScrollDown)
    }

    @ViewBuilder private var profileRoot: some View {
        if let username {
            ProfileView(model: ProfileModel(username: username, social: social, session: session), onRequireLogin: onShowLogin, onLogout: onLogout)
        } else {
            ProfilePlaceholderView(username: nil, onShowLogin: onShowLogin, onLogout: onLogout)
                .navigationTitle("Profil")
        }
    }

    @ViewBuilder private func destination(for route: AppRoute, push: @escaping (AppRoute) -> Void, zoomNamespace: Namespace.ID?) -> some View {
        switch route {
        case .post(let post):
            let screen = PostDetailView(
                model: PostDetailModel(slug: post.slug, post: post.post, posts: posts, session: session),
                onOpenPost: { slug in push(.post(PostRoute(slug: slug))) },
                onRequireLogin: onShowLogin,
                onOpenProfile: { name in push(.profile(name)) },
                onOpenTag: { name in push(.tag(name)) },
                onOpenCommunity: { slug in push(.community(slug)) }
            )
            if let zoomNamespace {
                screen.navigationTransition(.zoom(sourceID: post.slug, in: zoomNamespace))
            } else {
                screen
            }
        case .profile(let name):
            ProfileView(model: ProfileModel(username: name, social: social, session: session), onRequireLogin: onShowLogin)
        case .tag(let name):
            FeedView(
                model: FeedModel(posts: posts, session: session, preferences: InMemoryFeedPreferencesStore(FeedPreferences(tags: [name]))),
                onOpenPost: { post in push(.post(PostRoute(slug: post.slug, post: post))) },
                onRequireLogin: onShowLogin,
                title: "#\(name)",
                onOpenAuthor: { author in push(.profile(author)) }
            )
        case .community(let slug):
            CommunityView(
                model: CommunityModel(slug: slug, posts: posts, session: session),
                feedModel: FeedModel(posts: posts, session: session, preferences: InMemoryFeedPreferencesStore(), community: slug),
                onOpenPost: { post in push(.post(PostRoute(slug: post.slug, post: post))) },
                onOpenAuthor: { author in push(.profile(author)) },
                onRequireLogin: onShowLogin
            )
        case .communities:
            CommunitiesView(model: CommunitiesModel(posts: posts), onOpenCommunity: { slug in push(.community(slug)) })
        case .users:
            UsersDirectoryView(model: UsersDirectoryModel(social: social), onOpenProfile: { name in push(.profile(name)) })
        case .settings:
            SettingsView(appearance: appearance, username: username, onLogout: onLogout)
        case .licences:
            LicencesView()
        }
    }
}

struct PlaceholderScreen: View {
    let text: String

    var body: some View {
        Text(text)
            .foregroundStyle(.secondary)
            .multilineTextAlignment(.center)
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(HejtoTheme.screenBackground)
    }
}

struct ProfilePlaceholderView: View {
    let username: String?
    let onShowLogin: () -> Void
    let onLogout: () -> Void

    var body: some View {
        VStack(spacing: 16) {
            if let username {
                AvatarView(urlString: nil, name: username, size: 72)
                Text("Zalogowano jako \(username)")
                    .font(.headline)
                Button("Wyloguj się", role: .destructive, action: onLogout)
                    .buttonStyle(.glass)
            } else {
                Text("Przeglądasz jako gość")
                    .font(.headline)
                Button("Zaloguj się", action: onShowLogin)
                    .buttonStyle(.glassProminent)
                    .tint(HejtoTheme.brand)
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(HejtoTheme.screenBackground)
    }
}
