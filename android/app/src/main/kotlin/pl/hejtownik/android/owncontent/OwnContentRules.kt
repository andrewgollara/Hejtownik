package pl.hejtownik.android.owncontent

import pl.hejtownik.core.model.Comment
import pl.hejtownik.core.model.Post
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

object OwnContentRules {

    val EditWindow = 60.minutes

    fun editWindowOpen(now: Instant, lastChange: Instant): Boolean = now - lastChange <= EditWindow

    fun lastChange(post: Post): Instant = post.updatedAt ?: post.createdAt

    fun lastChange(comment: Comment): Instant = comment.updatedAt ?: comment.createdAt
}
