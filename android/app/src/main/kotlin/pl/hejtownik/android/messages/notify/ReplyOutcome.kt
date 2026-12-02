package pl.hejtownik.android.messages.notify

import pl.hejtownik.android.settings.MessageTextMode

sealed interface ReplyOutcome {

    class Sent(val text: String) : ReplyOutcome {
        override fun toString(): String = "Sent"
    }

    class Failed(val text: String, val unknown: Boolean) : ReplyOutcome {
        override fun toString(): String = "Failed(unknown=$unknown)"
    }

    class NotReady(val text: String) : ReplyOutcome {
        override fun toString(): String = "NotReady"
    }

    data object Blank : ReplyOutcome

    data object Dropped : ReplyOutcome
}

sealed interface ReplyRepost {

    data object Unchanged : ReplyRepost

    data object None : ReplyRepost

    class Sent(val ownLine: String?) : ReplyRepost {
        override fun toString(): String = "Sent"
    }

    class Failed(val line: String, val offerOpen: Boolean = true) : ReplyRepost {
        override fun toString(): String = "Failed(offerOpen=$offerOpen)"
    }
}

fun repostFor(outcome: ReplyOutcome, mode: MessageTextMode, strings: NotifyStrings): ReplyRepost = when (outcome) {
    is ReplyOutcome.Sent -> ReplyRepost.Sent(if (mode == MessageTextMode.Never) null else outcome.text.take(NOTIFICATION_LINE_LIMIT))
    is ReplyOutcome.Failed -> failedLine(outcome.text, mode, bare = if (outcome.unknown) strings.notConfirmed else strings.notSent, with = if (outcome.unknown) strings::notConfirmedWith else strings::notSentWith)
    is ReplyOutcome.NotReady -> failedLine(outcome.text, mode, bare = strings.notSent, with = strings::notSentWith)
    ReplyOutcome.Blank -> ReplyRepost.Unchanged
    ReplyOutcome.Dropped -> ReplyRepost.None
}

private fun failedLine(text: String, mode: MessageTextMode, bare: String, with: (String) -> String): ReplyRepost.Failed =
    ReplyRepost.Failed(if (mode == MessageTextMode.Never || text.isBlank()) bare else with(text.take(NOTIFICATION_LINE_LIMIT)))
