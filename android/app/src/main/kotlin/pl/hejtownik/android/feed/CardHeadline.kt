package pl.hejtownik.android.feed

import pl.hejtownik.designsystem.component.PostCardUi
import pl.hejtownik.designsystem.text.cleanExcerpt

internal fun PostCardUi.headline(): String = title.ifBlank { cleanExcerpt(excerptMarkdown).trim() }
