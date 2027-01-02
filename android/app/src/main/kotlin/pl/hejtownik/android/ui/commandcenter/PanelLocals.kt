package pl.hejtownik.android.ui.commandcenter

import androidx.compose.runtime.staticCompositionLocalOf
import pl.hejtownik.android.commandcenter.NeedsYou
import pl.hejtownik.android.commandcenter.PanelMarkActions
import pl.hejtownik.android.commandcenter.PanelMarks

internal val LocalNeedsYou = staticCompositionLocalOf { NeedsYou.Unlimited }

internal val LocalPanelMarks = staticCompositionLocalOf { PanelMarks.Untracked }

internal val LocalPanelMarkActions = staticCompositionLocalOf { PanelMarkActions() }
