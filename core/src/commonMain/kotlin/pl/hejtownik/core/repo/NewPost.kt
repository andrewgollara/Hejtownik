package pl.hejtownik.core.repo

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import pl.hejtownik.core.markup.MarkupSanitizer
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
        val poll: NewPoll? = null,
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

data class NewPoll(val title: String, val options: List<String>) {
    val question: String get() = cleanText(title)

    val answers: List<String> get() = options.map(::cleanText)

    fun problem(): PollProblem? {
        val question = question
        val texts = answers
        return when {
            question.isEmpty() -> PollProblem.QuestionEmpty
            question.length > MAX_TEXT -> PollProblem.QuestionTooLong
            texts.size < MIN_OPTIONS -> PollProblem.TooFewOptions
            texts.size > MAX_OPTIONS -> PollProblem.TooManyOptions
            texts.any { it.isEmpty() } -> PollProblem.OptionEmpty
            texts.any { it.length > MAX_TEXT } -> PollProblem.OptionTooLong
            texts.map { it.lowercase() }.toSet().size != texts.size -> PollProblem.OptionsRepeat
            else -> null
        }
    }

    companion object {
        fun cleanText(raw: String): String {
            val sb = StringBuilder(raw.length)
            for (c in MarkupSanitizer.normalise(raw)) {
                when {
                    c == '\n' || c == '\t' || c == '\u2028' || c == '\u2029' -> sb.append(' ')
                    MarkupSanitizer.isBidi(c) || c in '\u200B'..'\u200F' || c in '\u2060'..'\u2064' || c == '\uFEFF' || c == '\u00AD' || c.isISOControl() -> Unit
                    else -> sb.append(c)
                }
            }
            return sb.toString().trim()
        }

        fun cut(text: String, max: Int): String {
            if (text.length <= max) return text
            var end = max
            if (end > 0 && text[end - 1].isHighSurrogate()) end--
            return text.substring(0, end)
        }

        const val MIN_OPTIONS: Int = 2
        const val MAX_OPTIONS: Int = 10
        const val MAX_TEXT: Int = 191
    }
}

enum class PollProblem { QuestionEmpty, QuestionTooLong, TooFewOptions, TooManyOptions, OptionEmpty, OptionTooLong, OptionsRepeat }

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
    (this@toJson as? NewPost.Discussion)?.poll?.let { poll ->
        put(
            "poll",
            buildJsonObject {
                put("title", poll.question)
                put("options", buildJsonArray { poll.answers.forEach { add(buildJsonObject { put("title", it) }) } })
            },
        )
    }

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

    UserAvatar("user_avatar"),
    UserBackground("user_background"),
    UserUserbar("user_userbar"),
}
