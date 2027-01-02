package pl.hejtownik.android.ui.watch

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun WithoutPersonalizedLearning(content: @Composable () -> Unit) {
    InterceptPlatformTextInput(interceptor = NoLearning, content = content)
}

@OptIn(ExperimentalComposeUiApi::class)
private val NoLearning = PlatformTextInputInterceptor { request, nextHandler ->
    nextHandler.startInputMethod(withoutPersonalizedLearning(request))
}

internal fun withoutPersonalizedLearning(request: PlatformTextInputMethodRequest): PlatformTextInputMethodRequest = object : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttrs: EditorInfo): InputConnection {
        val connection = request.createInputConnection(outAttrs)
        outAttrs.imeOptions = outAttrs.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        return connection
    }
}
