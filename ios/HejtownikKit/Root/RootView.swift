import SwiftUI

public struct RootView: View {
    @State private var model: RootModel
    @State private var appearance: AppearanceModel
    private let session: SessionClient
    private let posts: PostsClient
    private let social: SocialClient
    private let openPostOnStart: String?

    public init(model: RootModel, session: SessionClient, posts: PostsClient, social: SocialClient, openPostOnStart: String? = nil) {
        _model = State(initialValue: model)
        _appearance = State(initialValue: AppearanceModel(store: UserDefaultsAppearanceStore()))
        self.session = session
        self.posts = posts
        self.social = social
        self.openPostOnStart = openPostOnStart
    }

    public var body: some View {
        Group {
            switch model.screen {
            case .splash:
                SplashView()
            case .login(let reason):
                LoginView(model: LoginModel(client: session, logoutReason: reason), onBrowseAsGuest: { model.browseAsGuest() })
            case .main(let username):
                MainShellView(
                    username: username,
                    session: session,
                    posts: posts,
                    social: social,
                    appearance: appearance,
                    openPostOnStart: openPostOnStart,
                    onShowLogin: { model.showLogin() },
                    onLogout: { model.logout() }
                )
            }
        }
        .tint(HejtoTheme.brand)
        .preferredColorScheme(appearance.choice.colorScheme)
        .task { model.start() }
    }
}

struct SplashView: View {
    var body: some View {
        VStack(spacing: 24) {
            BrandMark(size: 96)
            ProgressView()
                .accessibilityLabel("Wczytywanie…")
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(HejtoTheme.screenBackground)
    }
}

struct BrandMark: View {
    let size: CGFloat

    var body: some View {
        Text("H")
            .font(.system(size: size * 0.46, weight: .bold, design: .rounded))
            .foregroundStyle(HejtoTheme.brand)
            .frame(width: size, height: size)
            .hejtoGlass(in: Circle())
            .accessibilityLabel("Hejtownik")
    }
}
