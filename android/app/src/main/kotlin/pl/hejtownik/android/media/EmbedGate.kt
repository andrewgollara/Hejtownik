package pl.hejtownik.android.media

import pl.hejtownik.android.settings.EmbedPolicy

enum class EmbedStep { LinkOnly, AskFirst, Play }

fun embedStep(policy: EmbedPolicy, canEmbed: Boolean, confirmed: Boolean): EmbedStep = when {
    !canEmbed || policy == EmbedPolicy.Never -> EmbedStep.LinkOnly
    policy == EmbedPolicy.Always || confirmed -> EmbedStep.Play
    else -> EmbedStep.AskFirst
}
