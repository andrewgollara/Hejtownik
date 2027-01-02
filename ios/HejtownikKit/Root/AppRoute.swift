import Foundation

enum AppRoute: Hashable {
    case post(PostRoute)
    case profile(String)
    case tag(String)
    case community(String)
    case communities
    case users
    case settings
    case licences
}
