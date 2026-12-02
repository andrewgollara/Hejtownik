package pl.hejtownik.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
data class UserWarning(
    @Serializable(with = LenientText::class) val reason: String? = null,
    @Serializable(with = LenientUserSummary::class) val author: UserSummary? = null,
    @Serializable(with = LenientText::class) val uuid: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
) {
    override fun toString(): String = "UserWarning(uuid=$uuid)"
}

@Serializable
data class UserBan(
    @Serializable(with = LenientText::class) val reason: String? = null,
    @Serializable(with = LenientText::class) val note: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("expire_at")
    val expireAt: Instant? = null,
    @Serializable(with = LenientText::class) val uuid: String? = null,
    @Serializable(with = LenientIsoInstantSerializer::class)
    @SerialName("created_at")
    val createdAt: Instant? = null,
) {

    fun isActiveAt(now: Instant): Boolean = expireAt == null || expireAt > now

    override fun toString(): String = "UserBan(uuid=$uuid)"
}

internal object LenientUserBan : OptionalBlock<UserBan>(UserBan.serializer())

enum class UserStatus {
    Normal, Banned, Locked, Deleted;

    companion object {
        fun fromWire(value: String?): UserStatus = when (value?.trim()?.lowercase()) {
            "banned" -> Banned
            "locked" -> Locked
            "deleted" -> Deleted
            else -> Normal
        }
    }
}

val UserProfile.accountStatus: UserStatus get() = UserStatus.fromWire(status)
val UserSummary.accountStatus: UserStatus get() = UserStatus.fromWire(status)
val Account.accountStatus: UserStatus get() = UserStatus.fromWire(status)
