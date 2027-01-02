import Foundation
import Testing
@testable import HejtownikKit

struct NavigationTargetsTests {
    func item(type: String = "comment", sender: String? = "marek_k", postSlug: String? = nil, resourceName: String? = nil) -> NotificationItem {
        NotificationItem(uuid: "n1", type: type, senderName: sender, createdAt: TestData.now, resourceName: resourceName, postSlug: postSlug)
    }

    @Test func aNotificationWithAPostOpensThePost() {
        #expect(NotificationTarget.of(item(postSlug: "moj-wpis")) == .post(slug: "moj-wpis"))
        #expect(NotificationTarget.of(item(type: "like", postSlug: "moj-wpis")) == .post(slug: "moj-wpis"))
    }

    @Test func aNewFollowerOpensTheirProfile() {
        #expect(NotificationTarget.of(item(type: "user_follow")) == .profile(username: "marek_k"))
        #expect(NotificationTarget.of(item(type: "user_follow", sender: nil)) == nil)
    }

    @Test func aCommentOrALikeWithoutAPostLeadsNowhere() {
        #expect(NotificationTarget.of(item(type: "followed_post_comment")) == nil)
        #expect(NotificationTarget.of(item(type: "like")) == nil)
        #expect(NotificationTarget.of(item(type: "system", sender: nil)) == nil)
    }

    @Test func anEmptyPostSlugIsNotATarget() {
        #expect(NotificationTarget.of(item(type: "comment", postSlug: "")) == nil)
    }
}

struct PollInfoTests {
    let poll = PollInfo(
        uuid: "p1",
        title: "Pytanie",
        options: [PollOptionInfo(title: "Tak", num: 1, numVotes: 3), PollOptionInfo(title: "Nie", num: 2, numVotes: 1)]
    )

    @Test func totalsAndSharesComeFromTheOptions() {
        #expect(poll.totalVotes == 4)
        #expect(poll.share(of: poll.options[0]) == 0.75)
        #expect(!poll.hasVoted)
        #expect(!poll.showsResults)
    }

    @Test func aPollWithNoVotesHasNoShares() {
        let empty = PollInfo(uuid: "p2", options: [PollOptionInfo(title: "A", num: 1)])
        #expect(empty.share(of: empty.options[0]) == 0)
    }

    @Test func votingCountsTheVoteOnceAndShowsTheResults() {
        let after = poll.voted(2)
        #expect(after.userVote == 2)
        #expect(after.totalVotes == 5)
        #expect(after.options[1].numVotes == 2)
        #expect(after.showsResults)
        #expect(after.voted(1) == after, "a second vote changes nothing")
        #expect(poll.voted(9) == poll, "an unknown option changes nothing")
    }

    @Test func aClosedPollShowsResultsWithoutAVote() {
        var closed = poll
        closed.isClosed = true
        #expect(closed.showsResults)
    }
}

@MainActor
struct PollVoteTests {
    func post(_ poll: PollInfo) -> PostSummary {
        PostSummary(slug: "post-1", poll: poll, author: TestData.author, createdAt: TestData.now)
    }

    let poll = PollInfo(uuid: "p1", options: [PollOptionInfo(title: "Tak", num: 1), PollOptionInfo(title: "Nie", num: 2)])

    @Test func aGuestIsSentToTheLoginAndNothingIsSent() {
        let client = FakePostsClient()
        let detail = PostDetailModel(slug: "post-1", post: post(poll), posts: client, session: FakeSessionClient(.loggedOut), now: { TestData.now })
        var asked = 0
        detail.votePoll(option: 1, onRequireLogin: { asked += 1 })
        #expect(asked == 1)
        #expect(client.writeCalls.isEmpty)
        #expect(detail.post?.poll?.hasVoted == false)
    }

    @Test func aVoteShowsTheResultAtOnceAndIsSent() async {
        let client = FakePostsClient()
        let detail = PostDetailModel(slug: "post-1", post: post(poll), posts: client, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        detail.votePoll(option: 2, onRequireLogin: {})
        #expect(detail.post?.poll?.userVote == 2)
        #expect(detail.post?.poll?.totalVotes == 1)
        for _ in 0..<400 where client.writeCalls.isEmpty { await Task.yield() }
        #expect(client.writeCalls == ["vote p1 2"])
    }

    @Test func aRefusedVoteIsTakenBack() async {
        let client = FakePostsClient()
        client.writeResult = .failure(.server)
        let detail = PostDetailModel(slug: "post-1", post: post(poll), posts: client, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        detail.votePoll(option: 1, onRequireLogin: {})
        for _ in 0..<400 where detail.actionError == nil { await Task.yield() }
        #expect(detail.post?.poll?.hasVoted == false)
        #expect(detail.actionError == .server)
    }

    @Test func aVoteTheServerAlreadyHoldsIsKept() async {
        let client = FakePostsClient()
        client.writeResult = .failure(.conflict)
        let detail = PostDetailModel(slug: "post-1", post: post(poll), posts: client, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        detail.votePoll(option: 1, onRequireLogin: {})
        for _ in 0..<400 where client.writeCalls.isEmpty { await Task.yield() }
        await Task.yield()
        #expect(detail.post?.poll?.userVote == 1)
        #expect(detail.actionError == nil)
    }
}

@MainActor
struct DirectoryAndCommunityTests {
    func users(_ names: [String]) -> Result<[ProfileInfo], AppError> {
        .success(names.map { ProfileInfo(username: $0) })
    }

    @Test func theDirectoryLoadsPagesAndStopsAtAnEmptyOne() async {
        let social = FakeSocialClient()
        social.directoryResults[1] = users(["a", "b"])
        social.directoryResults[2] = users(["b", "c"])
        let model = UsersDirectoryModel(social: social)
        model.load()
        await model.task?.value
        #expect(model.users.map(\.username) == ["a", "b"])
        model.loadNext()
        await model.task?.value
        #expect(model.users.map(\.username) == ["a", "b", "c"], "a repeated user is dropped")
        model.loadNext()
        await model.task?.value
        #expect(model.endReached)
        #expect(social.directoryRequests == ["- false 1", "- false 2", "- false 3"])
    }

    @Test func aNotFoundAfterTheFirstPageIsTheEnd() async {
        let social = FakeSocialClient()
        social.directoryResults[1] = users(["a"])
        social.directoryResults[2] = .failure(.notFound)
        let model = UsersDirectoryModel(social: social)
        model.load()
        await model.task?.value
        model.loadNext()
        await model.task?.value
        #expect(model.endReached)
        #expect(model.appendError == nil)
        #expect(model.state == .loaded)
    }

    @Test func theQueryAndTheOrderAreSent() async {
        let social = FakeSocialClient()
        let model = UsersDirectoryModel(social: social)
        model.query = "  ka "
        model.sortByName = true
        model.load()
        await model.task?.value
        #expect(social.directoryRequests == ["ka true 1"])
    }

    @Test func aFailedFirstPageShowsTheError() async {
        let social = FakeSocialClient()
        social.directoryResults[1] = .failure(.network)
        let model = UsersDirectoryModel(social: social)
        model.load()
        await model.task?.value
        #expect(model.state == .failed(.network))
    }

    @Test func aGuestCannotJoinACommunity() async {
        let client = FakePostsClient()
        let model = CommunityModel(slug: "ogolna", posts: client, session: FakeSessionClient(.loggedOut))
        model.load()
        await model.task?.value
        var asked = 0
        model.toggleMember(onRequireLogin: { asked += 1 })
        #expect(asked == 1)
        #expect(client.writeCalls.isEmpty)
    }

    @Test func joiningIsOptimisticAndTakenBackOnARefusal() async {
        let client = FakePostsClient()
        client.communityInfoResult = .success(CommunityInfo(slug: "ogolna", name: "Ogólna", numMembers: 10))
        let model = CommunityModel(slug: "ogolna", posts: client, session: FakeSessionClient(.loggedIn("kasia")))
        model.load()
        await model.task?.value
        model.toggleMember(onRequireLogin: {})
        #expect(model.info?.isMember == true)
        #expect(model.info?.numMembers == 11)
        await model.task?.value
        #expect(client.writeCalls == ["member ogolna true"])
        client.writeResult = .failure(.server)
        model.toggleMember(onRequireLogin: {})
        await model.task?.value
        #expect(model.info?.isMember == true, "leaving was refused")
        #expect(model.actionError == .server)
    }

    @Test func theCommunityFeedAsksForItsCommunity() async {
        let client = FakePostsClient()
        client.feedPages[1] = TestData.page(["p1"], hasNext: false)
        let feed = FeedModel(posts: client, session: FakeSessionClient(.loggedOut), preferences: InMemoryFeedPreferencesStore(), community: "ogolna", now: { TestData.now })
        feed.start()
        await feed.firstPageTask?.value
        #expect(client.feedRequests.first?.community == "ogolna")
        #expect(feed.items.map(\.slug) == ["p1"])
    }

    @Test func theCommunitiesListLoadsForAQuery() async {
        let client = FakePostsClient()
        let model = CommunitiesModel(posts: client)
        model.query = " kot "
        model.load()
        await model.task?.value
        #expect(model.items.map(\.slug) == ["ogolna"])
        #expect(model.state == .loaded)
    }
}

@MainActor
struct AppearanceAndImageTests {
    @Test func theChoiceIsReadAtStartAndSavedWhenItChanges() {
        let store = InMemoryAppearanceStore(.dark)
        let model = AppearanceModel(store: store)
        #expect(model.choice == .dark)
        model.select(.light)
        #expect(model.choice == .light)
        #expect(store.value == .light)
    }

    @Test func theChoicesMapToColorSchemes() {
        #expect(AppearanceChoice.system.colorScheme == nil)
        #expect(AppearanceChoice.light.colorScheme == .light)
        #expect(AppearanceChoice.dark.colorScheme == .dark)
    }

    @Test func aLargePictureIsScaledDownAndASmallOneIsKept() {
        #expect(ImageReencoder.targetSize(for: CGSize(width: 4_096, height: 2_048)) == CGSize(width: 2_048, height: 1_024))
        #expect(ImageReencoder.targetSize(for: CGSize(width: 800, height: 600)) == CGSize(width: 800, height: 600))
        #expect(ImageReencoder.targetSize(for: .zero) == .zero)
    }

    @Test func somethingThatIsNotAPictureIsRefused() {
        #expect(ImageReencoder.jpeg(from: Data("not a picture".utf8)) == nil)
    }

    @Test func aNewPostUploadsItsPicturesFirstAndSendsTheirUuids() async {
        let client = FakePostsClient()
        let compose = ComposeModel(posts: client, session: FakeSessionClient(.loggedIn("kasia")))
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        compose.content = "Treść"
        compose.addImage(PickedImage(data: Data([1, 2, 3])))
        compose.addImage(PickedImage(data: Data([4, 5, 6])))
        compose.send()
        for _ in 0..<400 where compose.phase == .sending { await Task.yield() }
        #expect(compose.phase == .sent)
        #expect(client.uploadedImages.map(\.forComment) == [false, false])
        #expect(client.writeCalls == ["createPost ogolna title=- link=- nsfw=false Treść images=img1,img2"])
    }

    @Test func aFailedUploadStopsTheSendAndKeepsTheText() async {
        let client = FakePostsClient()
        client.uploadResults = [.failure(.server)]
        let compose = ComposeModel(posts: client, session: FakeSessionClient(.loggedIn("kasia")))
        compose.community = CommunityOption(slug: "ogolna", name: "Ogólna")
        compose.content = "Treść"
        compose.addImage(PickedImage(data: Data([1])))
        compose.send()
        for _ in 0..<400 where compose.phase == .sending { await Task.yield() }
        #expect(compose.phase == .failed(.server))
        #expect(client.writeCalls.isEmpty)
        #expect(compose.content == "Treść")
    }

    @Test func thePictureLimitDependsOnTheKindOfPost() {
        let compose = ComposeModel(posts: FakePostsClient(), session: FakeSessionClient(.loggedIn("kasia")))
        for index in 0..<6 { compose.addImage(PickedImage(data: Data([UInt8(index)]))) }
        #expect(compose.images.count == 4)
        compose.kind = .link
        #expect(compose.imageLimit == 1)
        #expect(!compose.canAddImage)
    }

    @Test func aCommentUploadsItsPicturesForAComment() async {
        let client = FakePostsClient()
        let detail = PostDetailModel(slug: "post-1", post: TestData.post("post-1"), posts: client, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        detail.addCommentImage(PickedImage(data: Data([1])))
        detail.draft = "Zdjęcie"
        detail.submit(onRequireLogin: {})
        for _ in 0..<400 where detail.sending { await Task.yield() }
        #expect(client.uploadedImages.map(\.forComment) == [true])
        #expect(client.writeCalls == ["createComment Zdjęcie parent=- images=img1"])
        #expect(detail.commentImages.isEmpty)
    }

    @Test func aPictureCannotBeAddedToAnEdit() {
        let client = FakePostsClient()
        let detail = PostDetailModel(slug: "post-1", post: TestData.post("post-1"), posts: client, session: FakeSessionClient(.loggedIn("kasia")), now: { TestData.now })
        let mine = CommentNode(uuid: "c1", content: "x", author: TestData.author, createdAt: TestData.now)
        detail.startEdit(of: mine)
        #expect(!detail.canAttachImage)
    }
}
