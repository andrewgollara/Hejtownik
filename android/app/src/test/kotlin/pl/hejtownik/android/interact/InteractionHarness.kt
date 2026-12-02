package pl.hejtownik.android.interact

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import pl.hejtownik.core.auth.SessionManager
import pl.hejtownik.core.repo.PostRepository

class InteractionHarness(
    dispatcher: CoroutineDispatcher,
    posts: PostRepository,
    session: SessionManager,
) {
    val store = PostStateStore()
    val messages = SnackbarController()
    val interactions = PostInteractions(posts, session, store, messages, CoroutineScope(dispatcher + SupervisorJob()))
}
