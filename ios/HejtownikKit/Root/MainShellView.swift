import SwiftUI

public enum MainTab: Hashable, Sendable {
    case feed, search, notifications, profile
}

struct MainShellView: View {
    let username: String?
    let session: SessionClient
    let posts: PostsClient
    let social: SocialClient
    let openPostOnStart: String?
    let onShowLogin: () -> Void
    let onLogout: () -> Void
    @State private var selection: MainTab = .feed
    @Namespace private var zoom
    @State private var composing = false
    @State private var feedPath: [PostRoute] = []
    @State private var searchPath: [SearchRoute] = []
    @State private var notificationsModel: NotificationsModel
    @State private var searchModel: SearchModel
    @State private var feedModel: FeedModel

    init(
        username: String?,
        session: SessionClient,
        posts: PostsClient,
        social: SocialClient,
        openPostOnStart: String?,
        onShowLogin: @escaping () -> Void,
        onLogout: @escaping () -> Void
    ) {
        self.username = username
        self.session = session
        self.posts = posts
        self.social = social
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
                        onOpenPost: { post in feedPath.append(PostRoute(slug: post.slug, post: post)) },
                        onRequireLogin: onShowLogin,
                        transitionNamespace: zoom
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
                    .navigationDestination(for: PostRoute.self) { route in
                        PostDetailView(
                            model: PostDetailModel(slug: route.slug, post: route.post, posts: posts, session: session),
                            onOpenPost: { slug in feedPath.append(PostRoute(slug: slug)) },
                            onRequireLogin: onShowLogin
                        )
                        .navigationTransition(.zoom(sourceID: route.slug, in: zoom))
                    }
                }
                .task {
                    if let slug = openPostOnStart, feedPath.isEmpty {
                        feedPath.append(PostRoute(slug: slug))
                    }
                }
            }
            Tab("Szukaj", systemImage: "magnifyingglass", value: MainTab.search) {
                NavigationStack(path: $searchPath) {
                    SearchView(
                        model: searchModel,
                        onOpenPost: { post in searchPath.append(.post(PostRoute(slug: post.slug, post: post))) },
                        onOpenProfile: { name in searchPath.append(.profile(name)) },
                        onRequireLogin: onShowLogin
                    )
                    .navigationDestination(for: SearchRoute.self) { route in
                        switch route {
                        case .post(let post):
                            PostDetailView(
                                model: PostDetailModel(slug: post.slug, post: post.post, posts: posts, session: session),
                                onOpenPost: { slug in searchPath.append(.post(PostRoute(slug: slug))) },
                                onRequireLogin: onShowLogin
                            )
                        case .profile(let name):
                            ProfileView(model: ProfileModel(username: name, social: social, session: session), onRequireLogin: onShowLogin)
                        }
                    }
                }
            }
            Tab("Powiadomienia", systemImage: "bell", value: MainTab.notifications) {
                NavigationStack {
                    NotificationsView(model: notificationsModel, onShowLogin: onShowLogin)
                }
            }
            Tab("Profil", systemImage: "person.crop.circle", value: MainTab.profile) {
                NavigationStack {
                    if let username {
                        ProfileView(model: ProfileModel(username: username, social: social, session: session), onRequireLogin: onShowLogin, onLogout: onLogout)
                    } else {
                        ProfilePlaceholderView(username: nil, onShowLogin: onShowLogin, onLogout: onLogout)
                            .navigationTitle("Profil")
                    }
                }
            }
        }
        .tabBarMinimizeBehavior(.onScrollDown)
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

enum SearchRoute: Hashable {
    case post(PostRoute)
    case profile(String)
}
