package pl.hejtownik.android.nav

import androidx.navigation3.runtime.NavKey

object MainBackStack {
    val root: MainDestination = MainDestination.Feed

    fun selectTopLevel(backStack: MutableList<NavKey>, destination: MainDestination) {
        backStack.removeAll { it != root }
        if (backStack.isEmpty()) backStack.add(root)
        if (destination != root) backStack.add(destination)
    }

    fun openPost(backStack: MutableList<NavKey>, slug: String, fromNotification: Boolean = false, commentUuid: String? = null): Boolean {
        if ((backStack.lastOrNull() as? PostDetail)?.slug == slug) return false
        backStack.add(PostDetail(slug, fromNotification, commentUuid?.takeIf { it.isNotBlank() }))
        return true
    }

    fun openProfile(backStack: MutableList<NavKey>, username: String): Boolean {
        val name = cleanUsernameOrNull(username) ?: return false
        if ((backStack.lastOrNull() as? UserProfile)?.username.equals(name, ignoreCase = true)) return false
        backStack.add(UserProfile(name))
        return true
    }

    fun openTag(backStack: MutableList<NavKey>, name: String): Boolean {
        val tag = cleanTagNameOrNull(name) ?: return false
        if ((backStack.lastOrNull() as? TagPage)?.name.equals(tag, ignoreCase = true)) return false
        backStack.add(TagPage(tag))
        return true
    }

    fun openCommunity(backStack: MutableList<NavKey>, slug: String): Boolean {
        val clean = slug.trim()
        if (clean.isEmpty() || clean.length > 100 || !clean.all { it.isLetterOrDigit() || it == '-' || it == '_' }) return false
        if ((backStack.lastOrNull() as? CommunityPage)?.slug.equals(clean, ignoreCase = true)) return false
        backStack.add(CommunityPage(clean))
        return true
    }

    fun openTagLists(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == TagLists) return false
        backStack.add(TagLists)
        return true
    }

    fun openMuteList(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == MuteList) return false
        backStack.add(MuteList)
        return true
    }

    fun openSavedPosts(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == SavedPosts) return false
        backStack.add(SavedPosts)
        return true
    }

    fun openSearch(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == SearchPage) return false
        backStack.add(SearchPage)
        return true
    }

    fun openUsersDirectory(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == UsersDirectory) return false
        backStack.add(UsersDirectory)
        return true
    }

    fun openCommunities(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == CommunitiesHub) return false
        backStack.add(CommunitiesHub)
        return true
    }

    fun openChristmasGift(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == ChristmasGiftPage) return false
        backStack.add(ChristmasGiftPage)
        return true
    }

    fun openCommandCenter(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == CommandCenterPage) return false
        backStack.add(CommandCenterPage)
        return true
    }

    fun openCommandCenterDemo(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == CommandCenterDemoPage) return false
        backStack.add(CommandCenterDemoPage)
        return true
    }

    fun openWatchEditor(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == WatchEditorPage) return false
        backStack.add(WatchEditorPage)
        return true
    }

    fun leaveCommandCenter(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() != CommandCenterPage) return false
        backStack.removeLastOrNull()
        return true
    }

    fun leaveWatchEditor(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() != WatchEditorPage) return false
        backStack.removeLastOrNull()
        return true
    }

    fun openReports(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == ReportsPage) return false
        backStack.add(ReportsPage)
        return true
    }

    fun openReportGroup(backStack: MutableList<NavKey>, type: String, identifier: String): Boolean {
        if (type.isBlank() || identifier.isBlank()) return false
        val key = ReportGroupPage(type, identifier)
        if (backStack.lastOrNull() == key) return false
        backStack.add(key)
        return true
    }

    fun openSettings(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == Settings) return false
        backStack.add(Settings)
        return true
    }

    fun openMessages(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == MessagesPage) return false
        backStack.add(MessagesPage)
        return true
    }

    fun openConversation(backStack: MutableList<NavKey>, uuid: String): Boolean {
        if (!isPlainConversationId(uuid)) return false
        if ((backStack.lastOrNull() as? ConversationPage)?.uuid == uuid) return false
        backStack.add(ConversationPage(uuid))
        return true
    }

    fun openNewConversation(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == NewConversationPage) return false
        backStack.add(NewConversationPage)
        return true
    }

    fun startConversation(backStack: MutableList<NavKey>, username: String): Boolean {
        val name = cleanUsernameOrNull(username) ?: return false
        if ((backStack.lastOrNull() as? StartConversationPage)?.username == name) return false
        backStack.add(StartConversationPage(name))
        return true
    }

    fun startConversationFromPicker(backStack: MutableList<NavKey>, username: String): Boolean {
        val name = cleanUsernameOrNull(username) ?: return false
        if (backStack.lastOrNull() == NewConversationPage) backStack.removeLastOrNull()
        backStack.add(StartConversationPage(name))
        return true
    }

    fun replaceStartWithConversation(backStack: MutableList<NavKey>, uuid: String): Boolean {
        if (backStack.lastOrNull() !is StartConversationPage || !isPlainConversationId(uuid)) return false
        backStack.removeLastOrNull()
        backStack.add(ConversationPage(uuid))
        return true
    }

    fun openAbout(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == About) return false
        backStack.add(About)
        return true
    }

    fun openBlockedUsers(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == BlockedUsers) return false
        backStack.add(BlockedUsers)
        return true
    }

    fun openWarnings(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == Warnings) return false
        backStack.add(Warnings)
        return true
    }

    fun openBans(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == Bans) return false
        backStack.add(Bans)
        return true
    }

    fun openProfileImages(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == ProfileImages) return false
        backStack.add(ProfileImages)
        return true
    }

    fun openLicenses(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == Licenses) return false
        backStack.add(Licenses)
        return true
    }

    fun openMemorialTexts(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == MemorialTextsEditor) return false
        backStack.add(MemorialTextsEditor)
        return true
    }

    fun openQuestAutomation(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == QuestAutomationSettings) return false
        backStack.add(QuestAutomationSettings)
        return true
    }

    fun openRouteSettings(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == RouteSettings) return false
        backStack.add(RouteSettings)
        return true
    }

    fun openLoreGuide(backStack: MutableList<NavKey>, celebrate: Boolean = false): Boolean {
        if (backStack.lastOrNull() is LoreGuide) return false
        backStack.add(LoreGuide(celebrate))
        return true
    }

    fun openVideoFeed(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == VideoFeedPage) return false
        backStack.add(VideoFeedPage)
        return true
    }

    fun openTinder(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == TinderPage) return false
        backStack.add(TinderPage)
        return true
    }

    fun openTinderMyWords(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == TinderMyWordsPage) return false
        backStack.add(TinderMyWordsPage)
        return true
    }

    fun openDrafts(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == DraftsPage) return false
        backStack.add(DraftsPage)
        return true
    }

    fun openQuests(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == QuestsPage) return false
        backStack.add(QuestsPage)
        return true
    }

    fun openHejtoStats(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == HejtoStatsPage) return false
        backStack.add(HejtoStatsPage)
        return true
    }

    fun openHejtoStatsRanking(backStack: MutableList<NavKey>, tag: String): Boolean {
        val name = cleanTagNameOrNull(tag) ?: return false
        if ((backStack.lastOrNull() as? HejtoStatsRankingPage)?.tag.equals(name, ignoreCase = true)) return false
        backStack.add(HejtoStatsRankingPage(name))
        return true
    }

    fun openHejtoStatsUser(backStack: MutableList<NavKey>, username: String): Boolean {
        val name = cleanUsernameOrNull(username) ?: return false
        if ((backStack.lastOrNull() as? HejtoStatsUserPage)?.name.equals(name, ignoreCase = true)) return false
        backStack.add(HejtoStatsUserPage(name))
        return true
    }

    fun openGivePioruny(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == GivePiorunyPage) return false
        backStack.add(GivePiorunyPage)
        return true
    }

    fun openCompose(backStack: MutableList<NavKey>): Boolean {
        if (backStack.lastOrNull() == ComposePost) return false
        backStack.add(ComposePost)
        return true
    }

    fun openPostDraft(backStack: MutableList<NavKey>, draft: String): Boolean {
        if (draft.isBlank() || (backStack.lastOrNull() as? ResumePostDraft)?.draft == draft) return false
        backStack.add(ResumePostDraft(draft))
        return true
    }

    fun openSharedPost(backStack: MutableList<NavKey>, token: Int, untouched: Set<Int> = emptySet()): Boolean {
        if ((backStack.lastOrNull() as? ComposeShared)?.token == token) return false
        backStack.removeAll { it is ComposeShared && it.token in untouched }
        backStack.add(ComposeShared(token))
        return true
    }

    fun openEditPost(backStack: MutableList<NavKey>, slug: String): Boolean {
        if (slug.isBlank() || (backStack.lastOrNull() as? EditPost)?.slug == slug) return false
        backStack.add(EditPost(slug))
        return true
    }

    fun showsShellChrome(backStack: List<NavKey>): Boolean = backStack.lastOrNull().let { it == null || it is MainDestination }

    fun isFeedOnTop(backStack: List<NavKey>): Boolean = backStack.lastOrNull() == root

    fun currentTopLevel(backStack: List<NavKey>): MainDestination =
        backStack.lastOrNull { it is MainDestination } as? MainDestination ?: root

    fun selectedIndex(backStack: List<NavKey>): Int = mainTabs.indexOf(currentTopLevel(backStack))
}
