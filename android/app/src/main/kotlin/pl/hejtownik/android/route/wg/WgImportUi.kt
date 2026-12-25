package pl.hejtownik.android.route.wg

sealed interface WgImportUi {
    data class Preview(val summary: WgSummary) : WgImportUi

    data class Rejected(val reject: WgReject) : WgImportUi

    data object NotSaved : WgImportUi

    data object Unreadable : WgImportUi
}
