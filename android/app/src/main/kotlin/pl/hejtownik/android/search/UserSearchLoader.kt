package pl.hejtownik.android.search

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import pl.hejtownik.core.model.UserProfile
import pl.hejtownik.core.repo.UserRepository

typealias UserListState = ResultListState<UserResultUi>

fun <S> UserSearchLoader(
    scope: CoroutineScope,
    users: UserRepository,
    holder: MutableStateFlow<S>,
    read: (S) -> UserListState,
    write: (S, UserListState) -> S,
    queryFor: () -> String?,
    pageSize: Int,
    isBlocked: (String) -> Boolean = { false },
): SearchListLoader<S, UserProfile, UserResultUi> = SearchListLoader(
    scope = scope,
    holder = holder,
    read = read,
    write = write,
    queryFor = queryFor,
    fetch = { query, page -> users.search(query, page = page, pageSize = pageSize) },
    keyOf = { it.username.lowercase() },
    toUi = UserProfile::toUserResult,
    accept = { !isBlocked(it.username) },
)
