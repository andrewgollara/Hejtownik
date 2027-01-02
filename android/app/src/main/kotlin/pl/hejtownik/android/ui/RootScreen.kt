package pl.hejtownik.android.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import pl.hejtownik.android.root.RootUiState
import pl.hejtownik.android.root.RootViewModel
import pl.hejtownik.android.root.contentKey
import pl.hejtownik.android.share.SharedPostInbox
import pl.hejtownik.android.ui.route.RouteBannerHost

@Composable
fun RootScreen(viewModel: RootViewModel = koinViewModel()) {
    val sharedPosts = koinInject<SharedPostInbox>()
    val logout: () -> Unit = viewModel::logout
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val stateHolder = rememberSaveableStateHolder()
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {

        RouteBannerHost {
            AnimatedContent(
                targetState = state,
                contentKey = { it.contentKey },
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "root",
            ) { current ->
                stateHolder.SaveableStateProvider(current.contentKey) {
                    when (current) {
                        RootUiState.Splash -> SplashScreen()
                        is RootUiState.Login -> LoginScreen(
                            sessionExpired = current.sessionExpired,
                            onBrowseAsGuest = viewModel::browseAsGuest,

                            onBack = if (current.fromGuest) viewModel::browseAsGuest else null,
                        )
                        is RootUiState.Main -> MainScreen(
                            username = current.username,
                            onShowLogin = viewModel::showLogin,
                            onLogout = {
                                sharedPosts.clear()
                                logout()
                            },
                        )
                    }
                }
            }
        }
    }
}
