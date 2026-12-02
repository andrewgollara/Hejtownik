import Foundation
import Observation

public enum ListState: Equatable, Sendable {
    case idle, loading, loaded, failed(AppError)
}

@Observable @MainActor
public final class NotificationsModel {
    public private(set) var items: [NotificationItem] = []
    public private(set) var state: ListState = .idle
    public private(set) var hasNext = false
    public private(set) var appending = false
    public private(set) var actionError: AppError?

    private let social: SocialClient
    private let session: SessionClient
    private let now: () -> Date
    private let calendar: Calendar
    private var nextPage = 1
    private var generation = 0
    private(set) var task: Task<Void, Never>?

    public init(social: SocialClient, session: SessionClient, now: @escaping () -> Date = { Date() }, calendar: Calendar = .hejto) {
        self.social = social
        self.session = session
        self.now = now
        self.calendar = calendar
    }

    public var isLoggedIn: Bool { session.current.isLoggedIn }
    public var unreadCount: Int { items.filter { !$0.isRead }.count }

    public func timeLabel(for item: NotificationItem) -> String {
        RelativeTime.label(createdAt: item.createdAt, now: now(), calendar: calendar)
    }

    public func refresh() {
        guard session.current.isLoggedIn else { return }
        generation += 1
        let mine = generation
        if items.isEmpty { state = .loading }
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.social.notifications(page: 1)
            guard mine == self.generation else { return }
            switch result {
            case .success(let page):
                self.items = page.items
                self.hasNext = page.hasNext && !page.items.isEmpty
                self.nextPage = 2
                self.state = .loaded
            case .failure(let error):
                if self.items.isEmpty { self.state = .failed(error) }
                else { self.actionError = error }
            }
        }
    }

    public func loadNext() {
        guard hasNext, !appending, state == .loaded else { return }
        appending = true
        let mine = generation
        task = Task { [weak self] in
            guard let self else { return }
            let result = await self.social.notifications(page: self.nextPage)
            guard mine == self.generation else { return }
            self.appending = false
            switch result {
            case .success(let page):
                let known = Set(self.items.map(\.uuid))
                self.items.append(contentsOf: page.items.filter { !known.contains($0.uuid) })
                self.hasNext = page.hasNext && !page.items.isEmpty
                self.nextPage += 1
            case .failure(let error):
                self.hasNext = false
                self.actionError = error
            }
        }
    }

    public func markAllRead() {
        guard session.current.isLoggedIn, unreadCount > 0 else { return }
        let before = items
        items = items.map { var copy = $0; copy.isRead = true; return copy }
        task = Task { [weak self] in
            guard let self else { return }
            if case .failure(let error) = await self.social.markAllNotificationsRead() {
                self.items = before
                self.actionError = error
            }
        }
    }
}
