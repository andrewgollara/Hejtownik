package pl.hejtownik.designsystem.component

private fun sampleComment(
    id: String,
    author: String,
    text: String,
    depth: Int,
    likes: Int = 0,
    liked: Boolean = false,
    time: String = "2 godz. temu",
    images: List<String> = emptyList(),
    replies: List<CommentUi> = emptyList(),
    rank: String? = null,
    rankColor: Int? = null,
) = CommentUi(
    id = id,
    authorName = author,
    authorAvatarUrl = null,
    authorRank = rank,
    authorRankColorRgb = rankColor,
    timeLabel = time,
    contentMarkdown = text,
    likeCount = likes,
    liked = liked,
    depth = depth,
    replies = replies,
    replyCount = replies.sumOf { it.replyCount + 1 },
    imageUrls = images,
)

val sampleComments: List<CommentUi> = listOf(
    sampleComment(
        id = "c1",
        author = "kasia",
        rank = "Autorytet",
        rankColor = 0x2E7D32,
        text = "Też tak myślałam, dopóki nie sprawdziłam z [@jan_kowalski](/uzytkownik/jan_kowalski). **Warto.**",
        depth = 0,
        likes = 12,
        liked = true,
        replies = listOf(
            sampleComment(
                id = "c1a",
                author = "jan_kowalski",
                text = "Dzięki! Zerknij jeszcze na [\\#kotlin](https://www.hejto.pl/tag/kotlin).",
                depth = 1,
                likes = 3,
                replies = listOf(
                    sampleComment(
                        id = "c1a1",
                        author = "łucja",
                        text = "A ja wolę po staremu.",
                        depth = 2,
                        time = "wczoraj",
                        replies = listOf(
                            sampleComment(
                                id = "c1a1a",
                                author = "kasia",
                                text = "Każdy ma swoje racje.",
                                depth = 3,
                                replies = listOf(
                                    sampleComment(
                                        id = "c1a1a1",
                                        author = "jan_kowalski",
                                        text = "Zgoda, ale przeczytaj to: [artykuł](https://example.com/artykul).",
                                        depth = 4,
                                        replies = listOf(
                                            sampleComment(id = "c1a1a1a", author = "łucja", text = "Przeczytałam, dobre.", depth = 5, likes = 1),
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            sampleComment(id = "c1b", author = "anonim", text = "+1", depth = 1, likes = 1000, time = "5 min temu"),
        ),
    ),
    sampleComment(
        id = "c2",
        author = "łucja",
        text = "Dłuższy komentarz, który zawija się do kilku linii, żeby było widać, jak wygląda tekst przy większej czcionce " +
            "i jak rozkłada się pasek reakcji pod spodem.",
        depth = 0,
        likes = 0,
        time = "teraz",
    ),
)

val samplePostDetail: PostDetailUi = PostDetailUi(
    title = "Material 3 Expressive w praktyce — pierwsze wrażenia",
    contentMarkdown = "Sprawdzam nowe komponenty razem z [@kasia](/uzytkownik/kasia).\n\n" +
        "Sprężynowe animacje robią robotę, a [\\#kotlin](https://www.hejto.pl/tag/kotlin) " +
        "i [\\#android](https://www.hejto.pl/tag/android) jak zwykle \\(prawie\\) bez niespodzianek.\n\n" +
        "- lista\n- punktów\n\n> cytat\n\n`kod` i **pogrubienie**.",
    kind = PostCardKind.Discussion,
    authorName = "jan_kowalski",
    authorAvatarUrl = null,
    authorRank = "Autorytet",
    authorRankColorRgb = 0x2E7D32,
    communityName = "Programowanie",
    timeLabel = "2 godz. temu",
    images = listOf(
        DetailImageUi("https://example.invalid/jeden.jpg"),
        DetailImageUi("https://example.invalid/dwa.jpg"),
        DetailImageUi("https://example.invalid/trzy.jpg"),
    ),
    link = null,
    offer = null,
    tags = listOf("kotlin", "android", "compose"),
    likeCount = 1_234,
    liked = false,
    commentCount = 22,
)

val sampleArticleDetail: PostDetailUi = samplePostDetail.copy(
    title = "Alternatywne metody na aktywne spalenie pączka",
    kind = PostCardKind.Article,
    images = emptyList(),
    communityName = "Zdrowie",
    tags = listOf("zdrowie", "sport", "bieganie"),
    likeCount = 48,
    liked = true,
    commentCount = 1,
)

val sampleLinkDetail: PostDetailUi = samplePostDetail.copy(
    title = "Nowe ustalenia po śmierci znanego kibica",
    kind = PostCardKind.Link,
    images = emptyList(),
    contentMarkdown = "Śledztwo dostało nowy wątek.",
    link = LinkBlockUi(
        url = "https://golero.pl/polska/nowe-ustalenia/",
        host = "golero.pl",
        title = "Nowe ustalenia po śmierci znanego kibica. Jeden z podejrzanych miał wcześniej zostać przez niego zaatakowany",
        faviconUrl = null,
    ),
)

val sampleOfferDetail: PostDetailUi = samplePostDetail.copy(
    title = "Irygator do zębów 800 ml za 161 zł",
    kind = PostCardKind.Offer,
    images = emptyList(),
    contentMarkdown = "Cena najniższa w historii. Kod działa do końca tygodnia.",
    offer = OfferBlockUi(
        price = PostPriceUi(sale = "161 zł", regular = "180 zł", coupon = "RABAT10"),
        storeUrl = "https://www.aliexpress.com/item/1005",
        storeHost = "aliexpress.com",
    ),
)

val sampleMaskedDetail: PostDetailUi = samplePostDetail.copy(
    contentMarkdown = "",
    images = emptyList(),
    maskReason = "Treści 18+",
)
