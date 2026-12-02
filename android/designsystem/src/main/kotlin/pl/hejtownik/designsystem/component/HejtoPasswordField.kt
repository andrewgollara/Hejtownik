package pl.hejtownik.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import pl.hejtownik.designsystem.R
import pl.hejtownik.designsystem.icon.HejtoIcons
import pl.hejtownik.designsystem.theme.HejtownikTheme

private const val MaskChar = '•'

@Composable
fun HejtoPasswordField(
    state: TextFieldState,
    label: String,
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDone: () -> Unit = {},
) {
    OutlinedSecureTextField(
        state = state,
        modifier = modifier.semantics {
            contentType = ContentType.Password

            if (!visible) editableText = AnnotatedString(MaskChar.toString().repeat(state.text.length))
        },
        enabled = enabled,
        label = { Text(label) },
        trailingIcon = {
            IconButton(onClick = { onVisibleChange(!visible) }, enabled = enabled) {
                Icon(
                    imageVector = if (visible) HejtoIcons.VisibilityOff else HejtoIcons.Visibility,
                    contentDescription = stringResource(if (visible) R.string.ds_password_hide else R.string.ds_password_show),
                )
            }
        },
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            imeAction = ImeAction.Done,
            autoCorrectEnabled = false,
        ),
        onKeyboardAction = KeyboardActionHandler { performDefaultAction ->
            onDone()
            performDefaultAction()
        },
    )
}

@PreviewLightDark
@Composable
private fun HejtoPasswordFieldPreview() {
    HejtownikTheme(dynamicColor = false) {
        Surface {

            val state = remember { TextFieldState("not-a-real-password") }
            var visible by remember { mutableStateOf(false) }
            HejtoPasswordField(
                state = state,
                label = "Hasło",
                visible = visible,
                onVisibleChange = { visible = it },
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
        }
    }
}
