import Foundation
import Testing
@testable import HejtownikKit

struct CommentTreeTests {
    func node(_ uuid: String, replies: [CommentNode] = []) -> CommentNode {
        CommentNode(uuid: uuid, content: uuid, author: TestData.author, createdAt: TestData.now, replies: replies)
    }

    @Test func flattensDepthFirstInOrderWithDepths() {
        let rows = CommentTree.flatten(SampleData.comments(now: TestData.now), collapsed: [])
        #expect(rows.map(\.id) == ["c1", "c1-1", "c1-1-1", "c2"])
        #expect(rows.map(\.depth) == [0, 1, 2, 0])
        #expect(rows.map(\.descendantCount) == [2, 1, 0, 0])
        #expect(rows.allSatisfy { !$0.isCollapsed })
    }

    @Test func collapsingHidesTheDescendantsButKeepsTheRow() {
        let rows = CommentTree.flatten(SampleData.comments(now: TestData.now), collapsed: ["c1"])
        #expect(rows.map(\.id) == ["c1", "c2"])
        #expect(rows[0].isCollapsed)
        #expect(rows[0].descendantCount == 2)
    }

    @Test func theIndentIsCappedWhileTheDepthKeepsCounting() {
        let deep = node("d0", replies: [node("d1", replies: [node("d2", replies: [node("d3", replies: [node("d4", replies: [node("d5", replies: [node("d6")])])])])])])
        let rows = CommentTree.flatten([deep], collapsed: [])
        #expect(rows.map(\.depth) == [0, 1, 2, 3, 4, 5, 6])
        #expect(rows.map(\.indentLevel) == [0, 1, 2, 3, 4, 4, 4])
    }

    @Test func aRepeatedUuidRendersOnce() {

        let twin = node("x")
        let rows = CommentTree.flatten([node("a", replies: [twin, twin]), twin], collapsed: [])
        #expect(rows.map(\.id) == ["a", "x"])
    }

    @Test func countIncludesReplies() {
        #expect(CommentTree.count(SampleData.comments(now: TestData.now)) == 4)
        #expect(CommentTree.count([]) == 0)
    }
}
