package pl.hejtownik.core.model

enum class ModeratorLevel(val rank: Int) {
    User(1),
    Moderator1(10),
    Moderator(100),
    Admin(1000),
    ;

    fun hasAtLeast(required: ModeratorLevel): Boolean = rank >= required.rank

    val isModerator: Boolean get() = hasAtLeast(Moderator1)

    companion object {

        fun fromRole(role: String): ModeratorLevel = when (role.trim().uppercase()) {
            "ROLE_ADMIN" -> Admin
            "ROLE_MODERATOR" -> Moderator
            "ROLE_MODERATOR_1" -> Moderator1
            else -> User
        }

        fun fromRoles(roles: List<String>): ModeratorLevel = roles.map(::fromRole).maxByOrNull { it.rank } ?: User
    }
}
