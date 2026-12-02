import SwiftUI
import HejtownikKit

@main
struct HejtownikApp: App {
    private let environment: AppEnvironment

    init() {
        environment = AppEnvironment.make()
    }

    var body: some Scene {
        WindowGroup {
            switch environment {
            case .probe:
                ProbeView()
            case .app(let clients):
                RootView(model: clients.rootModel, session: clients.session, posts: clients.posts, social: clients.social, openPostOnStart: clients.openPostOnStart)
            }
        }
    }
}
