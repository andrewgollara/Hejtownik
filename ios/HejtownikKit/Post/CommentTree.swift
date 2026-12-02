import Foundation

public struct CommentRow: Equatable, Identifiable, Sendable {
    public var id: String { node.uuid }
    public let node: CommentNode

    public let depth: Int

    public let indentLevel: Int

    public let descendantCount: Int
    public let isCollapsed: Bool
}

public enum CommentTree {
    public static let maxIndent = 4

    public static func flatten(_ nodes: [CommentNode], collapsed: Set<String>) -> [CommentRow] {
        var rows: [CommentRow] = []
        var visited = Set<String>()
        for node in nodes {
            append(node, depth: 0, collapsed: collapsed, visited: &visited, into: &rows)
        }
        return rows
    }

    public static func count(_ nodes: [CommentNode]) -> Int {
        nodes.reduce(0) { $0 + 1 + count($1.replies) }
    }

    private static func append(_ node: CommentNode, depth: Int, collapsed: Set<String>, visited: inout Set<String>, into rows: inout [CommentRow]) {
        guard visited.insert(node.uuid).inserted else { return }
        let isCollapsed = collapsed.contains(node.uuid)
        rows.append(CommentRow(node: node, depth: depth, indentLevel: min(depth, maxIndent), descendantCount: count(node.replies), isCollapsed: isCollapsed))
        if isCollapsed { return }
        for reply in node.replies {
            append(reply, depth: depth + 1, collapsed: collapsed, visited: &visited, into: &rows)
        }
    }
}
