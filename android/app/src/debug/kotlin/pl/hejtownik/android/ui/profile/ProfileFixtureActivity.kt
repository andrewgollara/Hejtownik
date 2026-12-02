package pl.hejtownik.android.ui.profile

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import pl.hejtownik.android.interact.RelationState
import pl.hejtownik.designsystem.theme.HejtownikTheme

class ProfileFixtureActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val state = intent.getStringExtra("state") ?: "other-note"
        val everything = ProfileUserActions(onReport = {}, onEditNote = {}, onWriteMessage = {})
        setContent {
            HejtownikTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.statusBarsPadding().verticalScroll(rememberScrollState())) {
                        val base = previewProfile(note = if (state == "other-note" || state == "other-blocked") "Zna się na kotach i na Androidzie." else null)
                        when (state) {
                            "own" -> ProfileHeader(base, RelationState(), isOwn = true, onFollowToggle = {}, onBlockToggle = {}, onLogoutClick = {}, onOpenSavedPosts = {})
                            "long" -> ProfileHeader(
                                base.copy(username = "bardzo_dlugi_pseudonim_uzytkownika", rank = "Bardzo długa nazwa rangi", description = null),
                                RelationState(), isOwn = false, onFollowToggle = {}, onBlockToggle = {}, userActions = everything,
                            )
                            "other-blocked" -> ProfileHeader(base, RelationState(blocked = true), isOwn = false, onFollowToggle = {}, onBlockToggle = {}, userActions = everything)
                            "other-followed" -> ProfileHeader(base, RelationState(followed = true), isOwn = false, onFollowToggle = {}, onBlockToggle = {}, userActions = everything)
                            "other-guest" -> ProfileHeader(
                                base.copy(stats = null, note = null), RelationState(), isOwn = false, onFollowToggle = {}, onBlockToggle = {},
                                userActions = ProfileUserActions(onReport = {}, onEditNote = {}),
                            )
                            else -> ProfileHeader(base, RelationState(), isOwn = false, onFollowToggle = {}, onBlockToggle = {}, userActions = everything)
                        }
                    }
                }
            }
        }
    }
}
