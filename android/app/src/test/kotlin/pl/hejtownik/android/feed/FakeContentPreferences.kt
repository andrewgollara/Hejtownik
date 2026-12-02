package pl.hejtownik.android.feed

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal class FakeContentPreferences(initial: ContentPreferences) : ContentPreferencesSource {
    val flow = MutableStateFlow(initial)
    override val preferences: StateFlow<ContentPreferences> = flow
}
