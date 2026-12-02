import Foundation
import Testing
@testable import HejtownikKit

struct PostCardMapperTests {
    let warsaw: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Warsaw")!
        return calendar
    }()

    func card(_ post: PostSummary, revealed: Bool = false) -> PostCardModel {
        PostCardMapper.card(for: post, now: TestData.now, calendar: warsaw, revealed: revealed)
    }

    func post(
        title: String = "Tytuł post-1",
        excerpt: String = "Treść",
        contentPlain: String = "",
        kind: PostKind = .discussion,
        images: [RemoteImage] = [],
        link: String? = nil,
        contentLinkURLs: [String] = [],
        regularPrice: String? = nil,
        salePrice: String? = nil,
        couponCode: String? = nil,
        avatarURLs: [String: String] = [:],
        nsfw: Bool = false,
        controversial: Bool = false,
        warContent: Bool = false,
        masked: Bool = false
    ) -> PostSummary {
        PostSummary(
            slug: "post-1", title: title, contentPlain: contentPlain, excerpt: excerpt, kind: kind, images: images, link: link,
            contentLinkURLs: contentLinkURLs, regularPrice: regularPrice, salePrice: salePrice, couponCode: couponCode,
            communityName: "Hydepark", author: AuthorInfo(username: "kasia", avatarURLs: avatarURLs), tags: ["koty", "zwierzaki"],
            nsfw: nsfw, controversial: controversial, warContent: warContent, masked: masked, numLikes: 12, numComments: 5,
            isLiked: true, createdAt: TestData.now.addingTimeInterval(-7_200)
        )
    }

    func picture(_ name: String = "a", scheme: String = "https", video: Bool = false) -> RemoteImage {
        RemoteImage(urls: [
            "250x250": "\(scheme)://cdn.hejto.pl/uploads/posts/images/250x250/\(name).jpg",
            "1200x900": "\(scheme)://cdn.hejto.pl/uploads/posts/images/1200x900/\(name).jpg",
        ], isVideo: video)
    }

    @Test func mapsTheFieldsEveryPostHas() {
        let model = card(post(title: "Ala ma kota", excerpt: "Krótko o kocie"))
        #expect(model.title == "Ala ma kota")
        #expect(model.excerpt == "Krótko o kocie")
        #expect(model.authorName == "kasia")
        #expect(model.communityName == "Hydepark")
        #expect(model.timeLabel == "2 godz. temu")
        #expect(model.tags == ["koty", "zwierzaki"])
        #expect(model.likeCount == 12)
        #expect(model.liked)
        #expect(model.commentCount == 5)
        #expect(model.titleMaxLines == 3)
    }

    @Test func theTitleIsCleanedOnce() {
        #expect(card(post(title: "Tom &amp; Jerry &#8211; &bdquo;test&rdquo;")).title == "Tom & Jerry – „test”")
        #expect(card(post(title: "\u{FEFF} Tytuł \u{200B}")).title == "Tytuł")
        #expect(card(post(title: "&amp;lt;")).title == "&lt;")
    }

    @Test func theExcerptIsCleanedOnceAndFallsBackToThePlainContent() {
        #expect(card(post(excerpt: "Tom &amp;amp; Jerry")).excerpt == "Tom &amp; Jerry")
        #expect(card(post(excerpt: "  ", contentPlain: "Cała treść")).excerpt == "Cała treść")
    }

    @Test func aLongExcerptIsClippedAtAWordWithAnEllipsis() {
        let model = card(post(excerpt: String(repeating: "słowo ", count: 100)))
        #expect(model.excerpt.count <= PostCardMapper.excerptMaxChars + 1)
        #expect(model.excerpt.hasSuffix("słowo…"))
        #expect(PostCardMapper.clip("krótki", max: 10) == "krótki")
        #expect(PostCardMapper.clip("1234567890", max: 10) == "1234567890")
        #expect(PostCardMapper.clip(String(repeating: "a", count: 200), max: 50) == String(repeating: "a", count: 50) + "…")
        #expect(PostCardMapper.clip("Ala ma kota i psa oraz kanarka", max: 15) == "Ala ma kota i…")
        #expect(PostCardMapper.clip(String(repeating: "a", count: 9) + "😀" + String(repeating: "b", count: 20), max: 10) == String(repeating: "a", count: 9) + "😀…")
    }

    @Test func anExcerptThatIsJustTheTitleOrTitleAndHashtagsIsDropped() {
        #expect(PostCardMapper.excerptAfterTitle(title: "#smacznejkawusi", excerpt: "#smacznejkawusi") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: "  Tytuł \n") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "Jak sądzicie?", excerpt: "Jak sądzicie? #hejto #glupiehejtozabawy #zalesie") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "\u{FEFF}Tytuł", excerpt: "Tytuł \u{200B}#a") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "Pomiar nr. 3301\nMasa: 104.5kg\nObwód: 103cm", excerpt: "Pomiar nr. 3301 Masa: 104.5kg Obwód: 103cm #swiniobicie") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "Cena (od 5+ zł)? [nowa] a.b", excerpt: "Cena (od 5+ zł)? [nowa] a.b #okazje") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "Tom &amp; Jerry", excerpt: "Tom &amp; Jerry #kot") == "")
    }

    @Test func anExcerptThatGoesOnAfterTheTitleIsKeptWhole() {
        #expect(PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: "Tytuł\n\nDalszy ciąg") == "Tytuł\n\nDalszy ciąg")
        #expect(PostCardMapper.excerptAfterTitle(title: "Kiedyś dowiesz się tak czu", excerpt: "Kiedyś dowiesz się tak czuł się chlip") == "Kiedyś dowiesz się tak czuł się chlip")
        #expect(PostCardMapper.excerptAfterTitle(title: "Ala", excerpt: "Alamakota") == "Alamakota")
        #expect(PostCardMapper.excerptAfterTitle(title: "Ala", excerpt: "Ala #") == "Ala #")
        #expect(PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: "Zupełnie inny tekst") == "Zupełnie inny tekst")
        #expect(PostCardMapper.excerptAfterTitle(title: "", excerpt: "Treść") == "Treść")
        #expect(PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: "tytuł i dalej") == "tytuł i dalej")
        #expect(PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: "") == "")
        #expect(PostCardMapper.excerptAfterTitle(title: "Pomiar nr. 3301\nMasa: 104.5kg", excerpt: "Pomiar nr. 3301 Masa: 104.5kg Edit: dalej tekst") == "Pomiar nr. 3301 Masa: 104.5kg Edit: dalej tekst")
    }

    @Test func aHugeTextIsNeitherScannedWholeNorTakenForARepeat() {
        let huge = "Tytuł " + String(repeating: "słowo ", count: 500_000)
        let shown = PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: huge)
        #expect(shown.hasPrefix("Tytuł słowo słowo"))
        #expect(shown.count <= PostCardMapper.excerptScanLimit)
        #expect(PostCardMapper.excerptAfterTitle(title: "Tytuł", excerpt: "Tytuł " + String(repeating: "#tag ", count: 100)) == "")
        let model = card(post(excerpt: "", contentPlain: String(repeating: "słowo ", count: 500_000)))
        #expect(model.excerpt.count <= PostCardMapper.excerptMaxChars + 1)
    }

    @Test func aCardWhoseExcerptWasOnlyItsTitleLetsTheTitleUseMoreLines() {
        let duplicate = card(post(title: "#kawa", excerpt: "#kawa"))
        #expect(duplicate.excerpt == "")
        #expect(duplicate.titleMaxLines == PostCardMapper.titleLinesWhenAlone)
        #expect(card(post(title: "Pierwsza linia", excerpt: "Pierwsza linia\n\nCiąg dalszy")).titleMaxLines == 3)
        #expect(card(post(title: "Sam tytuł", excerpt: "")).titleMaxLines == 3)
    }

    @Test func picturesAndAvatarsAreHttpsOnlyAndVideosAreSkipped() {
        #expect(card(post(images: [picture("first"), picture("second")])).imageURL == "https://cdn.hejto.pl/uploads/posts/images/1200x900/first.jpg")
        #expect(card(post(images: [picture(scheme: "http")])).imageURL == nil)
        #expect(card(post(images: [RemoteImage(urls: ["1200x900": "javascript:alert(1)"])])).imageURL == nil)
        #expect(card(post(images: [picture("clip", video: true), picture("still")])).imageURL == "https://cdn.hejto.pl/uploads/posts/images/1200x900/still.jpg")
        #expect(card(post(images: [picture("clip", video: true)])).imageURL == nil)
        #expect(card(post()).imageURL == nil)
        let avatar = ["100x100": "https://cdn.hejto.pl/uploads/users/images/avatars/100x100/u.jpg", "250x250": "https://cdn.hejto.pl/uploads/users/images/avatars/250x250/u.jpg"]
        #expect(card(post(avatarURLs: avatar)).authorAvatarURL == "https://cdn.hejto.pl/uploads/users/images/avatars/250x250/u.jpg")
        #expect(card(post(avatarURLs: ["250x250": "http://cdn.hejto.pl/u.jpg"])).authorAvatarURL == nil)
        #expect(card(post()).authorAvatarURL == nil)
    }

    @Test func aLinkPostShowsTheHostOfItsFirstOpenableLink() {
        #expect(card(post(kind: .link, link: "https://www.golero.pl/polska/nowe-ustalenia?x=1")).linkHost == "golero.pl")
        #expect(card(post(kind: .link, link: "http://Example.COM:8080/x")).linkHost == "example.com")
        #expect(card(post(kind: .link, link: nil, contentLinkURLs: ["https://golero.pl/a", "https://other.example/b"])).linkHost == "golero.pl")
        #expect(card(post(kind: .link, link: "javascript:alert(1)")).linkHost == nil)
        #expect(card(post(kind: .link, link: "https://good@evil.example/")).linkHost == nil)
        #expect(card(post(kind: .link, link: "javascript:alert(1)", contentLinkURLs: ["https://golero.pl/a"])).linkHost == "golero.pl")
        #expect(card(post(kind: .offer, link: "https://bit.ly/3A8PKfH")).linkHost == nil)
        #expect(card(post(kind: .discussion, link: "https://golero.pl/a")).linkHost == nil)
    }

    @Test func anOfferShowsItsPricesAndCouponWithTheCurrency() {
        #expect(card(post(kind: .offer, regularPrice: "180", salePrice: "161", couponCode: "RABAT10")).price == PriceModel(sale: "161 zł", regular: "180 zł", coupon: "RABAT10"))
        #expect(card(post(kind: .offer, regularPrice: "$39.86", salePrice: "36,86 zł")).price == PriceModel(sale: "36,86 zł", regular: "$39.86", coupon: nil))
        #expect(card(post(kind: .offer, salePrice: "1 299,99")).price?.sale == "1 299,99 zł")
        #expect(card(post(kind: .offer, salePrice: "161.50")).price?.sale == "161.50 zł")
        #expect(card(post(kind: .offer, regularPrice: "161", salePrice: "161")).price == PriceModel(sale: "161 zł", regular: nil, coupon: nil))
        #expect(card(post(kind: .offer, couponCode: " KOD ")).price == PriceModel(sale: nil, regular: nil, coupon: "KOD"))
        #expect(card(post(kind: .offer, regularPrice: " ", salePrice: "", couponCode: nil)).price == nil)
        #expect(card(post(kind: .discussion, regularPrice: "180", salePrice: "161")).price == nil)
    }

    @Test func eachSensitiveFlagMasksWithItsReasonAndTheMostSpecificWins() {
        #expect(card(post()).maskReason == nil)
        #expect(card(post(nsfw: true)).maskReason == "Treści 18+")
        #expect(card(post(warContent: true)).maskReason == "Treści o wojnie")
        #expect(card(post(controversial: true)).maskReason == "Treści kontrowersyjne")
        #expect(card(post(masked: true)).maskReason == "Treść ukryta")
        #expect(card(post(nsfw: true, controversial: true, warContent: true, masked: true)).maskReason == "Treści 18+")
        #expect(card(post(controversial: true, warContent: true, masked: true)).maskReason == "Treści o wojnie")
        #expect(card(post(controversial: true, masked: true)).maskReason == "Treści kontrowersyjne")
    }

    @Test func aMaskedCardCarriesNothingThatCouldGiveThePostAway() {
        let masked = card(post(excerpt: "wrażliwa treść", kind: .link, images: [picture()], link: "https://www.golero.pl/x", nsfw: true))
        #expect(masked.excerpt == "")
        #expect(masked.imageURL == nil)
        #expect(masked.linkHost == nil)
        #expect(masked.title == "Tytuł post-1", "the title, tags and author stay visible")
        #expect(masked.tags == ["koty", "zwierzaki"])
        let offer = card(post(kind: .offer, salePrice: "161", couponCode: "KOD", controversial: true))
        #expect(offer.price == nil)
    }

    @Test func aRevealedPostIsShownInFull() {
        let revealed = card(post(excerpt: "wrażliwa treść", kind: .link, images: [picture()], link: "https://www.golero.pl/x", nsfw: true), revealed: true)
        #expect(revealed.maskReason == nil)
        #expect(revealed.excerpt == "wrażliwa treść")
        #expect(revealed.imageURL == "https://cdn.hejto.pl/uploads/posts/images/1200x900/a.jpg")
        #expect(revealed.linkHost == "golero.pl")
        #expect(card(post(kind: .offer, salePrice: "161", couponCode: "KOD", controversial: true), revealed: true).price == PriceModel(sale: "161 zł", regular: nil, coupon: "KOD"))
    }
}
