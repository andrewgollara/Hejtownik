import Foundation
import HejtownikKit

@MainActor
enum AppEnvironment {
    struct Clients {
        let rootModel: RootModel
        let session: SessionClient
        let posts: PostsClient
        let social: SocialClient
        let openPostOnStart: String?
    }

    case app(Clients)

    case probe

    #if DEBUG
    static let scenario: LaunchScenario? = LaunchScenario.parse(UserDefaults.standard.string(forKey: LaunchScenario.launchArgumentKey))
    #else
    static let scenario: LaunchScenario? = nil
    #endif

    static func make() -> AppEnvironment {
        let session: SessionClient
        let posts: PostsClient
        let social: SocialClient
        let guestStore: GuestFlagStore
        var openPostOnStart: String? = nil
        switch scenario {
        case .keychainProbe:
            return .probe
        case .sampleFeed:
            session = SampleSessionClient(initial: .loggedOut)
            posts = SamplePostsClient()
            social = SampleSocialClient()
            guestStore = InMemoryGuestFlagStore(true)
        case .samplePost:
            session = SampleSessionClient(initial: .loggedOut)
            posts = SamplePostsClient()
            social = SampleSocialClient()
            guestStore = InMemoryGuestFlagStore(true)
            openPostOnStart = SampleData.discussionSlug
        case .liveFeed:
            CoreStart.startOnce()
            session = CoreSessionClient()
            posts = CorePostsClient()
            social = CoreSocialClient()
            guestStore = InMemoryGuestFlagStore(true)
        case .login:
            CoreStart.startOnce()
            session = CoreSessionClient()
            posts = CorePostsClient()
            social = CoreSocialClient()
            guestStore = InMemoryGuestFlagStore(false)
        case nil:
            CoreStart.startOnce()
            session = CoreSessionClient()
            posts = CorePostsClient()
            social = CoreSocialClient()
            guestStore = UserDefaultsGuestFlagStore()
        }
        let rootModel = RootModel(client: session, guestStore: guestStore)
        return .app(Clients(rootModel: rootModel, session: session, posts: posts, social: social, openPostOnStart: openPostOnStart))
    }
}
