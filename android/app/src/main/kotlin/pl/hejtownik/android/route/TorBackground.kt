package pl.hejtownik.android.route

fun torKeptInBackground(loggedIn: Boolean, messageNotificationsOn: Boolean, questRemindersOn: Boolean): Boolean =
    loggedIn && (messageNotificationsOn || questRemindersOn)
