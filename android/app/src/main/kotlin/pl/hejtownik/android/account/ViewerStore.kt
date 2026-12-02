package pl.hejtownik.android.account

import pl.hejtownik.android.profile.ViewerAccount
import pl.hejtownik.core.model.ModeratorLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ViewerStore {
    private val _username = MutableStateFlow<String?>(null)
    val username: StateFlow<String?> = _username.asStateFlow()

    private val _account = MutableStateFlow<ViewerAccount?>(null)
    val account: StateFlow<ViewerAccount?> = _account.asStateFlow()

    private val _moderatorLevel = MutableStateFlow(ModeratorLevel.User)

    val moderatorLevel: StateFlow<ModeratorLevel> = _moderatorLevel.asStateFlow()

    @Volatile
    private var moderatorRevoked = false

    fun revokeModerator() {
        moderatorRevoked = true
        _moderatorLevel.value = ModeratorLevel.User
    }

    private val _ban = MutableStateFlow<pl.hejtownik.android.standing.BanNotice?>(null)

    val ban: StateFlow<pl.hejtownik.android.standing.BanNotice?> = _ban.asStateFlow()

    fun setBan(notice: pl.hejtownik.android.standing.BanNotice?) {
        _ban.value = notice
    }

    fun set(username: String?) {
        val name = username?.trim()?.takeIf { it.isNotEmpty() }
        val before = _username.value
        _username.value = name
        if (_account.value?.username?.equals(name, ignoreCase = true) != true) _account.value = null
        if (_account.value == null) _moderatorLevel.value = ModeratorLevel.User
        if (name == null || !name.equals(before, ignoreCase = true)) moderatorRevoked = false

        if (name == null || !name.equals(before, ignoreCase = true)) _ban.value = null
    }

    fun setAccount(account: ViewerAccount) {
        val name = account.username.trim().takeIf { it.isNotEmpty() } ?: return
        if (!name.equals(_username.value, ignoreCase = true)) _ban.value = null
        if (!name.equals(_username.value, ignoreCase = true)) moderatorRevoked = false
        _username.value = name
        _account.value = account
        _moderatorLevel.value = if (moderatorRevoked) ModeratorLevel.User else account.moderatorLevel
    }

    fun isViewer(name: String): Boolean = username.value?.equals(name, ignoreCase = true) == true
}
