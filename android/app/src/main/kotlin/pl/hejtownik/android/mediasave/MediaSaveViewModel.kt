package pl.hejtownik.android.mediasave

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope

class MediaSaveViewModel(saver: MediaSaver) : ViewModel() {
    val controller = MediaSaveController(saver, viewModelScope)
}
