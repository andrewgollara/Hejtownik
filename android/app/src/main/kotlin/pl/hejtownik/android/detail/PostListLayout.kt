package pl.hejtownik.android.detail

import pl.hejtownik.designsystem.component.MediaUi
import pl.hejtownik.designsystem.component.PostDetailUi

internal fun PostDetailUi.showsLinkCard(): Boolean =
    link != null && !linkIsPreviewed && media.none { it is MediaUi.LinkPreview && it.url == link?.url }

internal fun commentsHeaderIndex(post: PostDetailUi, bodyBlocks: Int, similarRow: Boolean = false): Int? {
    if (post.maskReason != null) return null
    var index = 1
    index += bodyBlocks
    if (post.images.isNotEmpty()) index++
    index += post.media.size
    if (post.showsLinkCard()) index++
    if (post.offer != null) index++
    if (post.tags.isNotEmpty()) index++
    if (similarRow) index++
    return index
}
