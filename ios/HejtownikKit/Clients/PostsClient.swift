import Foundation

public protocol PostsClient: AnyObject {
    func feed(_ request: FeedRequest) async -> Result<FeedPage, AppError>
    func post(slug: String) async -> Result<PostSummary, AppError>
    func comments(slug: String, page: Int, ordering: CommentOrdering) async -> Result<CommentPage, AppError>
    func like(slug: String) async -> Result<Void, AppError>
    func unlike(slug: String) async -> Result<Void, AppError>

    func setFavorite(slug: String, _ on: Bool) async -> Result<Void, AppError>
    func setFollow(slug: String, _ on: Bool) async -> Result<Void, AppError>
    func setCommentLike(slug: String, uuid: String, _ liked: Bool) async -> Result<Void, AppError>
    func createComment(slug: String, content: String, parent: String?, imageUuids: [String]) async -> Result<Void, AppError>
    func editComment(slug: String, uuid: String, content: String, parent: String?) async -> Result<Void, AppError>
    func deleteComment(slug: String, uuid: String) async -> Result<Void, AppError>
    func deletePost(slug: String) async -> Result<Void, AppError>
    func editPost(slug: String, content: String, title: String?) async -> Result<Void, AppError>
    func createPost(_ draft: NewPostDraft) async -> Result<Void, AppError>
    func communities(query: String?, page: Int) async -> Result<[CommunityOption], AppError>
    func community(slug: String) async -> Result<CommunityInfo, AppError>
    func setCommunityMember(slug: String, _ on: Bool) async -> Result<Void, AppError>
    func votePoll(pollUuid: String, option: Int) async -> Result<Void, AppError>
    func uploadImage(_ image: PickedImage, forComment: Bool) async -> Result<String, AppError>
    func editableText(stored: String) -> String
    func storedText(stored: String, edited: String) -> String
}
