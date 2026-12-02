package pl.hejtownik.android.ui.profile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import pl.hejtownik.android.R
import pl.hejtownik.designsystem.component.HejtoProfileSkeleton
import pl.hejtownik.designsystem.component.HejtoState
import pl.hejtownik.designsystem.component.HejtoStateAction
import pl.hejtownik.designsystem.component.HejtoStateKind
import pl.hejtownik.designsystem.component.HejtoNavBarDefaults

@Composable
fun GuestProfilePanel(onShowLogin: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().padding(bottom = HejtoNavBarDefaults.ContentBottomPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            HejtoState(
                kind = HejtoStateKind.Locked,
                title = stringResource(R.string.profile_guest),
                body = stringResource(R.string.profile_guest_body),
                preview = { HejtoProfileSkeleton(animated = false) },
                action = { HejtoStateAction(text = stringResource(R.string.profile_login), onClick = onShowLogin) },
            )
        }
    }
}

@Composable
fun LogoutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.logout_dialog_title)) },
        text = { Text(stringResource(R.string.logout_dialog_body)) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.logout_dialog_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.logout_dialog_cancel)) }
        },
    )
}
