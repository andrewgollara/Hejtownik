package pl.hejtownik.core.repo

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.model.Post
import pl.hejtownik.core.model.PostType

sealed interface NewPost {
    val community: String
    val content: String
    val imageUuids: List<String>
    val nsfw: Boolean

    data class Discussion(
        override val community: String,
        override val content: String,
        override val imageUuids: List<String> = emptyList(),
        override val nsfw: Boolean = false,
    ) : NewPost

    data class Link(
        override val community: String,
        val title: String,
        val link: String,
        override val content: String,
        override val imageUuids: List<String> = emptyList(),
        override val nsfw: Boolean = false,
    ) : NewPost
}

internal val NewPost.wireType: String
    get() = when (this) {
        is NewPost.Discussion -> "discussion"
        is NewPost.Link -> "link"
    }

internal fun NewPost.toJson(emptyVideo: Boolean = false): JsonObject = buildJsonObject {
    put("type", wireType)
    if (this@toJson is NewPost.Link) {
        put("title", title.trim())
        put("link", link.trim())
    }
    put("content", content.trim())
    put("community", community.trim())
    put("tags", JsonArray(emptyList()))
    put("images", imagesJson(imageUuids))
    put("nsfw", nsfw)

    if (emptyVideo) put("video", "")
}

fun Post.asEditable(content: String, title: String? = null): NewPost? {
    val communitySlug = community?.slug?.takeIf { it.isNotBlank() } ?: return null
    if (video != null) return null
    if (images.any { it.uuid.isNullOrBlank() }) return null
    val uuids = images.sortedBy { it.position ?: Int.MAX_VALUE }.mapNotNull { it.uuid }
    return when (type) {
        PostType.Discussion -> NewPost.Discussion(communitySlug, content, uuids, nsfw)
        PostType.Link -> NewPost.Link(communitySlug, title ?: this.title, link?.takeIf { it.isNotBlank() } ?: return null, content, uuids, nsfw)
        else -> null
    }
}

internal fun imagesJson(uuids: List<String>): JsonArray = buildJsonArray {
    uuids.forEachIndexed { index, uuid ->
        add(
            buildJsonObject {
                put("uuid", uuid)
                put("position", index + 1)
            },
        )
    }
}

enum class UploadTarget(internal val wire: String) {

    Post("post"),

    Comment("post_comment"),

    Attachment("attachment"),
}
