package pl.hejtownik.android.nav

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface ShellTarget {
    class Post(val slug: String, val fromNotification: Boolean = false) : ShellTarget {
        override fun equals(other: Any?) = other is Post && other.slug == slug && other.fromNotification == fromNotification
        override fun hashCode() = slug.hashCode() * 31 + fromNotification.hashCode()
        override fun toString() = "ShellTarget.Post"
    }

    class Profile(val username: String) : ShellTarget {
        override fun equals(other: Any?) = other is Profile && other.username == username
        override fun hashCode() = username.hashCode()
        override fun toString() = "ShellTarget.Profile"
    }

    class Tag(val name: String) : ShellTarget {
        override fun equals(other: Any?) = other is Tag && other.name == name
        override fun hashCode() = name.hashCode()
        override fun toString() = "ShellTarget.Tag"
    }
}

class ShellRequests {
    private val _openNotifications = MutableStateFlow(false)
    val openNotifications: StateFlow<Boolean> = _openNotifications.asStateFlow()

    private val _openQuests = MutableStateFlow(false)
    val openQuests: StateFlow<Boolean> = _openQuests.asStateFlow()

    private val _content = MutableStateFlow<ShellTarget?>(null)
    val content: StateFlow<ShellTarget?> = _content.asStateFlow()

    fun requestNotificationsTab() {
        _openNotifications.value = true
    }

    fun consumeNotificationsTab() {
        _openNotifications.value = false
    }

    fun requestQuests() {
        _openQuests.value = true
    }

    fun consumeQuests() {
        _openQuests.value = false
    }

    fun requestContent(target: ShellTarget) {
        _content.value = target
    }

    fun consumeContent() {
        _content.value = null
    }
}
