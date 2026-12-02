package pl.hejtownik.android.messages

import android.content.Context
import pl.hejtownik.android.R
import pl.hejtownik.android.feed.RelativeTimeStrings
import pl.hejtownik.android.feed.ResourceFeedStrings

class ResourceMessageStrings(
    context: Context,
    private val times: RelativeTimeStrings = ResourceFeedStrings(context),
) : MessageStrings, RelativeTimeStrings by times {
    private val app = context.applicationContext

    override val dayToday: String get() = app.getString(R.string.messages_day_today)
    override val dayYesterday: String get() = app.getString(R.string.messages_day_yesterday)
    override val unknownUser: String get() = app.getString(R.string.messages_unknown_user)
    override val noText: String get() = app.getString(R.string.messages_no_text)
    override val attachmentImage: String get() = app.getString(R.string.messages_attachment_image)
    override val attachmentVideo: String get() = app.getString(R.string.messages_attachment_video)
    override val attachmentOther: String get() = app.getString(R.string.messages_attachment_other)

    override fun minePrefix(excerpt: String): String = app.getString(R.string.messages_mine_prefix, excerpt)
}
