import Foundation

public enum SampleData {
    public static let kasia = AuthorInfo(username: "kasia", rank: "Sum", rankColorHex: "#ff9034")
    public static let marek = AuthorInfo(username: "marek_k", rank: "GURU", rankColorHex: "#2195f3")
    public static let ola = AuthorInfo(username: "ola.w")

    public static let discussionSlug = "poranna-kawa-i-nowy-projekt-w-kotlinie"

    public static func posts(now: Date = Date()) -> [PostSummary] {
        [
            PostSummary(
                slug: discussionSlug,
                title: "Poranna kawa i nowy projekt w Kotlinie",
                content: "Zaczynam dziś [\\#kotlin](https://www.hejto.pl/tag/kotlin) na iOS. Dzięki [@marek_k](/uzytkownik/marek_k) za **cierpliwość** \\(i kawę\\).",
                contentPlain: "Zaczynam dziś #kotlin na iOS. Dzięki @marek_k za cierpliwość (i kawę).",
                excerpt: "Zaczynam dziś #kotlin na iOS. Dzięki @marek_k za cierpliwość (i kawę).",
                communityName: "Hydepark",
                author: kasia,
                tags: ["kawa", "kotlin"],
                numLikes: 12,
                numComments: 4,
                createdAt: now.addingTimeInterval(-2 * 3_600)
            ),
            PostSummary(
                slug: "jak-zaczelismy-pisac-hejtownika",
                title: "Jak zaczęliśmy pisać Hejtownika",
                content: "Długa historia o jednym rdzeniu i dwóch aplikacjach.\n\nNajpierw był Ktor, potem Compose, a teraz SwiftUI.",
                contentPlain: "Długa historia o jednym rdzeniu i dwóch aplikacjach. Najpierw był Ktor, potem Compose, a teraz SwiftUI.",
                excerpt: "Długa historia o jednym rdzeniu i dwóch aplikacjach. Najpierw był Ktor, potem Compose, a teraz SwiftUI.",
                kind: .article,
                communityName: "Programowanie",
                author: marek,
                tags: ["programowanie"],
                numLikes: 1_234,
                numComments: 57,
                isLiked: true,
                createdAt: now.addingTimeInterval(-5 * 3_600)
            ),
            PostSummary(
                slug: "nowe-ustalenia-w-sprawie-biletow",
                title: "Nowe ustalenia w sprawie biletów miesięcznych",
                excerpt: "Od stycznia bilet miesięczny ma kosztować mniej. Szczegóły w artykule.",
                kind: .link,
                link: "https://www.golero.pl/polska/nowe-ustalenia?x=1",
                communityName: "Wiadomości",
                author: ola,
                tags: ["komunikacja"],
                numLikes: 8,
                numComments: 2,
                createdAt: now.addingTimeInterval(-30 * 3_600)
            ),
            PostSummary(
                slug: "sluchawki-za-pol-ceny",
                title: "Słuchawki za pół ceny",
                excerpt: "Dobre słuchawki w promocji, kod działa do niedzieli.",
                kind: .offer,
                link: "https://sklep.example/sluchawki",
                regularPrice: "180",
                salePrice: "161",
                couponCode: "RABAT10",
                communityName: "Okazje",
                author: marek,
                tags: ["okazje", "audio"],
                numLikes: 3,
                numComments: 1,
                createdAt: now.addingTimeInterval(-3 * 86_400)
            ),
            PostSummary(
                slug: "wieczor-nie-dla-dzieci",
                title: "Wieczór nie dla dzieci",
                excerpt: "Ten tekst nie powinien być widoczny przed kliknięciem.",
                author: ola,
                tags: ["nsfw"],
                nsfw: true,
                numLikes: 40,
                numComments: 9,
                createdAt: now.addingTimeInterval(-2 * 86_400)
            ),
        ]
    }

    public static func comments(now: Date = Date()) -> [CommentNode] {
        [
            CommentNode(
                uuid: "c1",
                content: "Ja tak mam nawet bez kawy. Szczególnie w poniedziałki.",
                contentPlain: "Ja tak mam nawet bez kawy. Szczególnie w poniedziałki.",
                author: marek,
                createdAt: now.addingTimeInterval(-90 * 60),
                numLikes: 2,
                replies: [
                    CommentNode(
                        uuid: "c1-1",
                        content: "[@marek_k](/uzytkownik/marek_k) poniedziałki są wymyślone, żeby kawa miała sens.",
                        contentPlain: "@marek_k poniedziałki są wymyślone, żeby kawa miała sens.",
                        author: kasia,
                        createdAt: now.addingTimeInterval(-80 * 60),
                        numLikes: 1,
                        replies: [
                            CommentNode(
                                uuid: "c1-1-1",
                                content: "[@kasia](/uzytkownik/kasia) to się nazywa argument.",
                                contentPlain: "@kasia to się nazywa argument.",
                                author: marek,
                                createdAt: now.addingTimeInterval(-70 * 60)
                            ),
                        ]
                    ),
                ]
            ),
            CommentNode(
                uuid: "c2",
                content: "Powodzenia z [\\#swiftui](https://www.hejto.pl/tag/swiftui)!",
                contentPlain: "Powodzenia z #swiftui!",
                author: ola,
                createdAt: now.addingTimeInterval(-20 * 60),
                numLikes: 5
            ),
        ]
    }

    public static func count(_ nodes: [CommentNode]) -> Int {
        nodes.reduce(0) { $0 + 1 + count($1.replies) }
    }
}
