package pl.hejtownik.android.interact

import pl.hejtownik.core.api.ApiResult
import pl.hejtownik.core.repo.TagRepository
import pl.hejtownik.core.repo.UserRepository

data class RelationState(val followed: Boolean = false, val blocked: Boolean = false)

interface RelationWrites {
    suspend fun follow(): ApiResult<Unit>
    suspend fun unfollow(): ApiResult<Unit>
    suspend fun block(): ApiResult<Unit>
    suspend fun unblock(): ApiResult<Unit>
}

fun userWrites(users: UserRepository, username: String): RelationWrites = object : RelationWrites {
    override suspend fun follow() = users.follow(username)
    override suspend fun unfollow() = users.unfollow(username)
    override suspend fun block() = users.block(username)
    override suspend fun unblock() = users.unblock(username)
}

fun tagWrites(tags: TagRepository, tag: String): RelationWrites = object : RelationWrites {
    override suspend fun follow() = tags.follow(tag)
    override suspend fun unfollow() = tags.unfollow(tag)
    override suspend fun block() = tags.block(tag)
    override suspend fun unblock() = tags.unblock(tag)
}

internal fun writeKindOf(subject: RelationSubject, relation: Relation, on: Boolean): WriteKind = when (subject) {
    RelationSubject.User -> when (relation) {
        Relation.Follow -> if (on) WriteKind.FollowUser else WriteKind.UnfollowUser
        Relation.Block -> if (on) WriteKind.BlockUser else WriteKind.UnblockUser
    }
    RelationSubject.Tag -> when (relation) {
        Relation.Follow -> if (on) WriteKind.FollowTag else WriteKind.UnfollowTag
        Relation.Block -> if (on) WriteKind.BlockTag else WriteKind.UnblockTag
    }
}

class RelationActions(
    private val subject: RelationSubject,
    private val name: String,
    private val runner: InteractionRunner,
    private val messages: SnackbarController,
    private val writes: RelationWrites,
    private val change: ((RelationState) -> RelationState) -> Unit,
) {
    fun toggleFollow(wantsFollowed: Boolean, onRequireLogin: () -> Unit) = switch(Relation.Follow, wantsFollowed, onRequireLogin, announce = true)

    fun toggleBlock(wantsBlocked: Boolean, onRequireLogin: () -> Unit) = switch(Relation.Block, wantsBlocked, onRequireLogin, announce = true)

    private fun switch(relation: Relation, wantsOn: Boolean, onRequireLogin: () -> Unit, announce: Boolean) {
        runner.run(
            Toggle(
                key = "relation:${subject.name}:${relation.name}:$name",
                what = writeKindOf(subject, relation, wantsOn),
                target = name,
                wantsOn = wantsOn,
                onRequireLogin = onRequireLogin,
                applyOptimistic = {
                    var changed = false
                    change { current ->
                        if (current.get(relation) == wantsOn) {
                            current
                        } else {
                            changed = true
                            current.with(relation, wantsOn)
                        }
                    }
                    changed
                },

                rollback = { change { current -> if (current.get(relation) == wantsOn) current.with(relation, !wantsOn) else current } },
                write = {
                    when (relation) {
                        Relation.Follow -> if (wantsOn) writes.follow() else writes.unfollow()
                        Relation.Block -> if (wantsOn) writes.block() else writes.unblock()
                    }
                },
                onDone = {
                    if (announce) {
                        messages.show(
                            SnackbarMessage(
                                SnackbarText.RelationChanged(subject, relation, added = wantsOn, name = name),
                                SnackbarAction(SnackbarActionLabel.Undo) { switch(relation, !wantsOn, onRequireLogin, announce = false) },
                            ),
                        )
                    }
                },
            ),
        )
    }

    private fun RelationState.get(relation: Relation): Boolean = if (relation == Relation.Follow) followed else blocked

    private fun RelationState.with(relation: Relation, on: Boolean): RelationState =
        if (relation == Relation.Follow) copy(followed = on) else copy(blocked = on)
}
