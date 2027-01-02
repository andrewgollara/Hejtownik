package pl.hejtownik.android

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppConfigGuardTest {

    private val appDir = File(checkNotNull(System.getProperty("user.dir"))).also {
        check(File(it, "build.gradle.kts").exists()) { "expected working dir android/app, got $it" }
    }
    private val designSystemDir = File(appDir.parentFile, "designsystem")
    private val LiveReadsPath = "livewatch/source/LiveReads.kt"

    private fun kotlinSources(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()

    private val mainSources: List<File>
        get() = kotlinSources(File(appDir, "src/main")) + kotlinSources(File(designSystemDir, "src/main"))

    private val featureSources: List<File>
        get() = checkNotNull(checkNotNull(appDir.parentFile).listFiles { dir -> dir.isDirectory && dir.name != "designsystem" && File(dir, "src/main").isDirectory })
            .flatMap { kotlinSources(File(it, "src/main")) }
            .also { assertTrue(it.isNotEmpty(), "found no feature sources: has the module layout changed?") }

    @Test
    fun applicationIdIsFixed() {
        val gradle = File(appDir, "build.gradle.kts").readText()
        assertTrue("""applicationId = "pl.hejtownik.app"""" in gradle, "applicationId must stay pl.hejtownik.app")
    }

    @Test
    fun manifestDisablesBackupAndEnablesPredictiveBack() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue("""android:allowBackup="false"""" in manifest, "Keystore-backed secrets must not be backed up")
        assertTrue("""android:fullBackupContent="@xml/backup_rules"""" in manifest)
        assertTrue("""android:dataExtractionRules="@xml/data_extraction_rules"""" in manifest)
        assertTrue("""android:usesCleartextTraffic="false"""" in manifest, "hejto.pl is HTTPS only; plain HTTP stays blocked")
        assertTrue("""android:enableOnBackInvokedCallback="true"""" in manifest, "predictive back must be enabled")
        assertTrue("""android:theme="@style/Theme.Hejtownik"""" in manifest)
        assertTrue("""android:name=".HejtownikApp"""" in manifest, "Koin starts in HejtownikApp")
    }

    @Test
    fun backupRulesExcludeTheSecretsDataStore() {

        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("datastore/hejtownik_secrets.preferences_pb" in rules, "$name must exclude the secrets DataStore")
            assertTrue("datastore/hejtownik_secrets.preferences_pb.tmp" in rules, "$name must exclude the DataStore .tmp sibling")
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue("<cloud-backup>" in extraction && "<device-transfer>" in extraction, "both transports need explicit rules")
        val secretsExcludes = Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_secrets\.preferences_pb"\s*/>""")
        assertTrue(
            secretsExcludes.findAll(extraction).count() >= 2,
            "data_extraction_rules.xml must exclude the secrets DataStore from cloud-backup AND device-transfer",
        )
    }

    @Test
    fun backupRulesExcludeTheTrendHistoryFileAndItIsNotTheSecretsFile() {

        val storage = withoutComments(File(appDir.parentFile.parentFile, "core/src/androidMain/kotlin/pl/hejtownik/core/auth/DataStoreStorage.kt").readText())
        assertTrue("name = \"hejtownik_history\"" in storage && "name = \"hejtownik_secrets\"" in storage, "two files: the secrets and the history")
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("datastore/hejtownik_history.preferences_pb" in rules, "$name must exclude the trend history file")
            assertTrue("datastore/hejtownik_history.preferences_pb.tmp" in rules, "$name must exclude its .tmp sibling")
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        val excludes = Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_history\.preferences_pb"\s*/>""")
        assertTrue(excludes.findAll(extraction).count() >= 2, "excluded from cloud-backup AND device-transfer")
        val app = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/HejtownikApp.kt").readText())
        assertTrue("historyStore = PlatformHistoryStore(" in app, "the app hands the history its own store")
        val module = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/di/AppModule.kt").readText())
        assertTrue(Regex("""SecretHistoryVault\(secrets = get<SecretStore>\(named\(HISTORY_STORE\)\)""").containsMatchIn(module), "the vault is bound to the history store, not the secrets")
    }

    @Test
    fun backupRulesExcludeTheSearchHistoryDataStore() {

        val store = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/search/DataStoreSearchHistory.kt").readText())
        assertTrue("\"hejtownik_search_history\"" in store, "the history file is named hejtownik_search_history")
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("datastore/hejtownik_search_history.preferences_pb" in rules, "$name must exclude the search history")
            assertTrue("datastore/hejtownik_search_history.preferences_pb.tmp" in rules, "$name must exclude its .tmp sibling")
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        val historyExcludes = Regex("""<exclude\s+domain="file"\s+path="datastore/hejtownik_search_history\.preferences_pb"\s*/>""")
        assertTrue(historyExcludes.findAll(extraction).count() >= 2, "excluded from cloud-backup AND device-transfer")
    }

    @Test
    fun backupRulesExcludeTheUnsentDrafts() {
        val store = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/editor/DraftPersistence.kt").readText())
        assertTrue("\"editor_drafts\"" in store, "the drafts file is named editor_drafts")
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("""<exclude domain="sharedpref" path="editor_drafts.xml" />""" in rules, "$name must exclude the drafts")
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(Regex("""<exclude\s+domain="sharedpref"\s+path="editor_drafts\.xml"\s*/>""").findAll(extraction).count() >= 2, "excluded from cloud-backup AND device-transfer")
    }

    @Test
    fun backupRulesExcludeTheRouteMode() {

        val store = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/route/RouteModeStore.kt").readText())
        assertTrue("\"hejtownik_route\"" in store, "the route file is named hejtownik_route")
        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            assertTrue("""<exclude domain="sharedpref" path="hejtownik_route.xml" />""" in rules, "$name must exclude the route mode")
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue(Regex("""<exclude\s+domain="sharedpref"\s+path="hejtownik_route\.xml"\s*/>""").findAll(extraction).count() >= 2, "excluded from cloud-backup AND device-transfer")
    }

    @Test
    fun theTorModuleAndTorsDataLiveInNoBackupStorageAndTheBackupRulesSayNoAnyway() {

        val source = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/route/TorModuleSource.kt").readText())
        assertTrue(Regex("""fun torModuleStore\(context: Context\): TorModuleStore\s*=\s*TorModuleStore\(File\(context\.noBackupFilesDir, "tor-module"\)""").containsMatchIn(source), "the module store is rooted at noBackupFilesDir/tor-module")
        assertTrue(Regex("""fun torDataDir\(context: Context\): File\s*=\s*File\(context\.noBackupFilesDir, "tor"\)""").containsMatchIn(source), "Tor's data directory is noBackupFilesDir/tor")

        val torFiles = withoutComments(File(appDir.parentFile, "tor-host/src/main/kotlin/pl/hejtownik/tor/TorFiles.kt").readText())
        assertTrue(Regex("""fun moduleRoot\(noBackupFilesDir: File\): File\s*=\s*File\(noBackupFilesDir, "tor-module"\)""").containsMatchIn(torFiles), "TorFiles roots the module at noBackupFilesDir/tor-module")
        assertTrue(Regex("""fun dataDir\(noBackupFilesDir: File\): File\s*=\s*File\(noBackupFilesDir, "tor"\)""").containsMatchIn(torFiles), "TorFiles roots tor's data at noBackupFilesDir/tor")

        val sources = listOf("main", "github").flatMap { set -> File(appDir, "src/$set/kotlin").walkTopDown().filter { it.isFile && it.extension == "kt" }.toList() }
        for (file in sources.filter { it.name != "TorModuleSource.kt" }) {
            val text = withoutComments(file.readText())
            assertFalse(Regex("""\b(filesDir|cacheDir|getExternalFilesDir|externalCacheDir|getDir)\b[^\n]*"tor(-module)?"""").containsMatchIn(text), "${file.name} puts the Tor module or its data into a backed-up directory")
        }

        for (name in listOf("backup_rules.xml", "data_extraction_rules.xml")) {
            val rules = File(appDir, "src/main/res/xml/$name").readText()
            for (path in listOf("tor-module", "tor-module-import", "tor")) {
                assertTrue(Regex("""<exclude\s+domain="file"\s+path="$path"\s*/>""").containsMatchIn(rules), "$name must exclude $path")
            }
        }
        val extraction = File(appDir, "src/main/res/xml/data_extraction_rules.xml").readText()
        for (path in listOf("tor-module", "tor-module-import", "tor")) {
            assertTrue(Regex("""<exclude\s+domain="file"\s+path="$path"\s*/>""").findAll(extraction).count() >= 2, "$path excluded from cloud-backup AND device-transfer")
        }
    }

    @Test
    fun theDraftCodeNeverLogsOrPrintsWhatWasWritten() {
        val files = mainSources.filter { "/pl/hejtownik/android/editor/" in it.invariantSeparatorsPath }
        assertTrue(files.map { it.name }.containsAll(listOf("DraftPersistence.kt", "MarkupEditorState.kt", "MarkupEditorUi.kt")), "the scan must reach the editor files")
        val output = Regex("""Log\.\w+\(|println\(|print\(|Timber|logger|\.log\(|printStackTrace""")
        for (file in files) assertFalse(output.containsMatchIn(withoutComments(file.readText())), "${file.name} must not log")
    }

    private val searchSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/search/" in path || "/pl/hejtownik/android/ui/search/" in path
        }

    @Test
    fun searchCodeNeverLogsOrPrintsWhatThePersonSearchedFor() {
        val names = searchSources.map { it.name }
        for (expected in listOf("SearchViewModel.kt", "RecentSearches.kt", "DataStoreSearchHistory.kt", "UserSearchLoader.kt", "SearchScreen.kt", "SearchResults.kt")) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")
        for (file in searchSources) {
            val hit = output.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: no logging or printing near a search query (${hit?.value})")
        }
    }

    @Test
    fun expressiveOptInLivesOnlyInDesignSystem() {

        for (file in featureSources) {
            assertFalse("ExperimentalMaterial3ExpressiveApi" in file.readText(), "${file.path}: the Expressive opt-in belongs to :android:designsystem only")
        }
    }

    @Test
    fun designSystemDoesNotDependOnCore() {
        val gradle = File(designSystemDir, "build.gradle.kts").readText()
        assertFalse("\":core\"" in gradle, "designsystem/build.gradle.kts must not reference :core")
        for (file in kotlinSources(File(designSystemDir, "src/main"))) {
            assertFalse("pl.hejtownik.core" in file.readText(), "${file.path}: the design system takes plain UI models, never core types")
        }
    }

    @Test
    fun tapTargetsUseTheScaledMinimumNeverAHardCoded48dp() {

        val hardCoded = Regex("""heightIn\(\s*min\s*=\s*48\.dp\s*\)|\.size\(\s*48\.dp\s*\)""")
        for (file in mainSources) {
            assertFalse(hardCoded.containsMatchIn(file.readText()), "${file.path}: a tap target's minimum is MinTouchTarget (designsystem.theme), not 48.dp")
        }
    }

    @Test
    fun theHotLikeThresholdIsOneConstantAndNoCodeComparesLikesToAnotherNumber() {

        val definitions = mainSources.filter { Regex("""\bHOT_LIKES\s*=""").containsMatchIn(it.readText()) }
        assertTrue(definitions.map { it.name } == listOf("PostMapper.kt"), "HOT_LIKES is defined in PostMapper.kt only, found ${definitions.map { it.path }}")
        val literalThreshold = Regex("""[Ll]ikes\s*(>=?|<=?)\s*\d{2,}""")
        for (file in mainSources) {
            assertFalse(literalThreshold.containsMatchIn(file.readText()), "${file.path}: compare likes to HOT_LIKES, not to a number of its own")
        }
    }

    @Test
    fun composablesReadStringsFromResources() {
        val literalText = Regex("""\bText\(\s*(text\s*=\s*)?"""")
        for (file in mainSources) {
            if (file.name.endsWith("SampleData.kt") || "Preview" in file.name) continue
            assertFalse(literalText.containsMatchIn(file.readText()), "${file.path}: user-visible strings live in res/values/strings.xml (Polish)")
        }
    }

    @Test
    fun manifestNamesClassesThatExist() {

        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        for (className in listOf("HejtownikApp", "MainActivity")) {
            assertTrue("""android:name=".$className"""" in manifest, "manifest must name .$className")
            assertTrue(File(appDir, "src/main/kotlin/pl/hejtownik/android/$className.kt").isFile, "$className.kt must exist in pl.hejtownik.android")
        }
    }

    @Test
    fun urlsAreOpenedOnlyThroughTheSchemeAllowList() {












        val launchAnywhere = Regex("""\.openUri\(|ACTION_VIEW""")
        val leaveHost = "/pl/hejtownik/android/ui/route/ExternalLeave.kt"
        val launchOutsideTheException = Regex("""startActivity\(|\bIntent\(""")
        val notifyExceptions = setOf("PendingIntents.kt", "SystemSettingsLinks.kt")
        for (file in mainSources) {
            if (file.name == "ExternalUrl.kt") continue
            val isException = file.name in notifyExceptions && "/pl/hejtownik/android/messages/notify/" in file.invariantSeparatorsPath
            val code = file.readText()
            if (file.name == "OpenSavedMedia.kt" && "/pl/hejtownik/android/mediasave/" in file.invariantSeparatorsPath) continue
            if (file.invariantSeparatorsPath.endsWith(leaveHost)) {
                assertFalse(Regex("""ACTION_VIEW|startActivity\(|\bIntent\(""").containsMatchIn(code), "${file.path}: the leave dialog only hands the address on to the wrapped handler")
                continue
            }
            assertFalse(launchAnywhere.containsMatchIn(code), "${file.path}: open URLs with UriHandler.openExternalUrl / openHejtoLink, never directly")
            if (!isException) assertFalse(launchOutsideTheException.containsMatchIn(code), "${file.path}: open URLs with UriHandler.openExternalUrl / openHejtoLink, never directly")
        }
    }

    @Test
    fun screensAndViewModelsDependOnTheSessionManagerOnly() {





        val compositionRoot = setOf("HejtownikApp.kt", "AppModule.kt", "WgConfigStore.kt", "WatchListStore.kt", "SecretHistoryVault.kt")
        val screens = featureSources.filter { it.name !in compositionRoot }
        assertTrue(screens.any { it.invariantSeparatorsPath.contains("/feed/") }, "the scan must reach the feed package too")
        for (file in screens) {
            val text = file.readText()
            assertFalse("SecretStore" in text || "SessionStore" in text, "${file.path}: depend on SessionManager, not on the stores")
        }
    }

    @Test
    fun noLoginErrorCauseIsEverRead() {

        for (file in kotlinSources(File(appDir, "src/main"))) {
            assertFalse(Regex("""\.cause\b""").containsMatchIn(file.readText()), "${file.path}: never read an exception cause or message from a LoginError")
        }
    }



    private val loginSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/login/" in path || it.name in setOf("LoginScreen.kt", "HejtoPasswordField.kt", "SecureWindow.kt")
        }

    private fun withoutComments(source: String): String = stripKotlinComments(source)

    private fun passwordHazards(source: String): List<String> {
        val code = withoutComments(source)
        val found = mutableListOf<String>()

        if (Regex("""\brememberSaveable\b|\brememberTextFieldState\b""").containsMatchIn(code)) found += "saves composition state (rememberSaveable / rememberTextFieldState)"

        val allowedKeys = setOf("KEY_USERNAME", "KEY_REMEMBER")
        val access = Regex("""(?:savedStateHandle|savedState|handle)\s*(?:\[\s*|\.(?:get|set|getStateFlow|remove|contains)(?:<[^>]*>)?\(\s*)([^\]\),\s]+)""")
        for (match in access.findAll(code)) {
            if (match.groupValues[1] !in allowedKeys) found += "saved state key ${match.groupValues[1]}"
        }
        if (Regex("""const\s+val\s+\w*\s*=\s*"[^"]*pass[^"]*"""", RegexOption.IGNORE_CASE).containsMatchIn(code)) found += "a key named after the password"

        if (Regex("""\bval\s+\w*pass\w*\s*:\s*(String|CharSequence|CharArray)""", RegexOption.IGNORE_CASE).containsMatchIn(code)) found += "a text property for the password"

        if (Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(""").containsMatchIn(code)) found += "logging or printing"

        if (Regex(""""[^"\n]*\$\{?\s*(password|secret)\b""").containsMatchIn(code)) found += "the password in a string template"
        return found
    }

    @Test
    fun loginCodeKeepsThePasswordOutOfSavedStateLogsAndStrings() {
        val sources = loginSources
        for (name in listOf("LoginViewModel.kt", "LoginUiState.kt", "LoginScreen.kt", "HejtoPasswordField.kt")) {
            assertTrue(sources.any { it.name == name }, "the scan must reach $name")
        }
        for (file in sources) {
            assertEquals(emptyList(), passwordHazards(file.readText()), "${file.path}: the password must stay in the text field and the one login call")
        }
    }

    @Test
    fun thePasswordFieldHidesWhatWasTypedFromAccessibilityServices() {




        val source = withoutComments(sources("HejtoPasswordField.kt").readText())
        assertTrue(Regex("""\beditableText\s*=""").containsMatchIn(source), "HejtoPasswordField must override editableText with a masked text")
        assertTrue(Regex("""\bcontentType\s*=\s*ContentType\.Password""").containsMatchIn(source), "the field must tell autofill it is a password")
    }

    @Test
    fun aRevealedPasswordIsShownInAWindowThatCannotBeCaptured() {



        val window = withoutComments(sources("SecureWindow.kt").readText())
        assertTrue("FLAG_SECURE" in window && Regex("""\baddFlags\(|\bsetFlags\(""").containsMatchIn(window), "SecureWindow.kt must set FLAG_SECURE")
        assertTrue(Regex("""\bclearFlags\(""").containsMatchIn(window), "and clear it on dispose")
        assertTrue("onDispose" in window, "the flag must not outlive the screen")
        val screen = withoutComments(sources("LoginScreen.kt").readText())
        assertTrue(Regex("""SecureWindowWhile\(\s*state\.showPassword\s*\)""").containsMatchIn(screen), "the login screen must go secure exactly while the password is shown")
    }

    private fun sources(name: String): File = loginSources.single { it.name == name }

    @Test
    fun thePasswordGuardRecognisesTheHazardsItIsMeantFor() {

        val saved = passwordHazards("""val p by rememberSaveable { mutableStateOf("") }""")
        assertTrue(saved.isNotEmpty(), "rememberSaveable")
        assertTrue(passwordHazards("""val s = rememberTextFieldState()""").isNotEmpty(), "rememberTextFieldState")
        assertTrue(passwordHazards("""savedStateHandle["login_password"] = secret""").isNotEmpty(), "a literal password key")
        assertTrue(passwordHazards("""savedStateHandle[KEY_PASSWORD] = secret""").isNotEmpty(), "a password key constant")
        assertTrue(passwordHazards("""savedStateHandle.set(KEY_USERNAME, v); savedStateHandle.getStateFlow(KEY_OTHER, 1)""").isNotEmpty(), "an unknown key")
        assertTrue(passwordHazards("""internal const val KEY_PW = "login_password"""").isNotEmpty(), "a key named after the password")
        assertTrue(passwordHazards("""val password: String = """"").isNotEmpty(), "a password property in the state")
        assertTrue(passwordHazards("""Log.d("login", "tried")""").isNotEmpty(), "Log")
        assertTrue(passwordHazards("""println(x)""").isNotEmpty(), "println")
        assertTrue(passwordHazards("""override fun toString() = "State(password=${'$'}password)"""").isNotEmpty(), "a template with the password")

        assertEquals(
            emptyList(),
            passwordHazards(
                """
                /** Never rememberSaveable the password; savedStateHandle["password"] is forbidden. */
                // println(password)
                savedStateHandle[KEY_USERNAME] = value
                val remember = savedStateHandle.get<Any?>(KEY_REMEMBER) as? Boolean
                fun login(password: CharSequence) { val secret = password.toString() }
                """.trimIndent(),
            ),
        )
    }



    private val writeSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/interact/" in path || "/pl/hejtownik/android/comment/" in path ||
                "/pl/hejtownik/android/newpost/" in path || "/pl/hejtownik/android/ui/newpost/" in path ||
                "/pl/hejtownik/android/community/" in path || "/pl/hejtownik/android/owncontent/" in path || "/pl/hejtownik/android/taglists/" in path || "/pl/hejtownik/android/ui/taglists/" in path || "/pl/hejtownik/android/ui/owncontent/" in path || "/pl/hejtownik/android/gift/" in path || "/pl/hejtownik/android/ui/gift/" in path || "/pl/hejtownik/android/ui/community/" in path ||
                it.name in setOf("CommentBar.kt", "ContentResolverImageReader.kt", "PickedImageLoader.kt", "ShellSnackbar.kt", "PostDetailViewModel.kt")
        }

    @Test
    fun theWritePathsAreScannedAtAll() {
        val names = writeSources.map { it.name }
        for (expected in listOf("PostInteractions.kt", "CommentComposerViewModel.kt", "ComposePostViewModel.kt", "ComposePostScreen.kt", "CommentBar.kt", "ContentResolverImageReader.kt", "CommunityPickerViewModel.kt", "CommunityPickerSheet.kt", "CommunityPick.kt", "ChristmasGiftViewModel.kt", "ChristmasGiftScreen.kt", "OwnContentActions.kt", "OwnContentDialogs.kt", "PostDetailViewModel.kt")) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
    }

    @Test
    fun deletingOwnContentIsReachableOnlyThroughTheConfirmationOfOwnContentActions() {

        val callers = mainSources.filter { Regex("""\.delete(Post|Comment)\(""").containsMatchIn(withoutComments(it.readText())) }.map { it.name }
        assertEquals(listOf("OwnContentActions.kt"), callers, "only OwnContentActions sends a delete of the viewer's own content")
        val source = withoutComments(writeSources.single { it.name == "OwnContentActions.kt" }.readText())
        val confirm = source.substringAfter("fun confirmDelete(").substringBefore("private sealed interface Outcome")
        assertTrue("val target = current.confirmDelete ?: return" in confirm, "nothing is sent unless a question is pending")
        assertTrue("if (current.deleting) return" in confirm, "a delete in flight blocks a second one")
        val asking = source.substringAfter("fun askDelete(").substringBefore("fun cancelDelete")
        assertFalse(Regex("""\.delete(Post|Comment)\(""").containsMatchIn(asking), "asking never deletes")
    }

    @Test
    fun editsOfOwnContentAreSentOnlyByThePostEditorAndTheCommentBar() {
        val callers = mainSources.filter { Regex("""\.edit(Post|Comment)\(""").containsMatchIn(withoutComments(it.readText())) }.map { it.name }.sorted()
        assertEquals(listOf("CommentComposerViewModel.kt", "ComposePostViewModel.kt"), callers)
        val editor = withoutComments(writeSources.single { it.name == "ComposePostViewModel.kt" }.readText())
        assertEquals(1, Regex("""\.editPost\(""").findAll(editor).count(), "the post editor sends its edit in one place, the one that follows the login check and the validation")
        val publish = editor.substringAfter("fun publish(").substringBefore("private suspend fun uploadPictures")
        val order = listOf("if (!isLoggedIn())", "canPublish", "validate(", "sendPost(").map { publish.indexOf(it) }
        assertTrue(order.all { it >= 0 } && order == order.sorted(), "publish() checks the login, then canPublish, then the validation, then sends: $order")
        assertEquals(2, Regex("""\bsendPost\(""").findAll(editor).count(), "sendPost (which holds the edit call) is defined once and called only from publish()")
        for (file in writeSources.filter { "owncontent" in it.invariantSeparatorsPath || it.name == "CommentComposerViewModel.kt" || it.name == "ComposePostViewModel.kt" }) {
            val code = withoutComments(file.readText())
            assertFalse("refreshOn401" in code || "HttpMethod" in code, "${file.name}: the app layer sends nothing by itself, it only calls the repository")
        }
    }

    @Test
    fun aPollVoteIsSentOnlyByThePostScreensViewModelAndOnlyForAMember() {


        val callers = mainSources.filter { Regex("""\.votePoll\(""").containsMatchIn(withoutComments(it.readText())) }.map { it.name }.sorted()
        assertEquals(listOf("PostDetailScreen.kt", "PostDetailViewModel.kt"), callers)
        val screen = withoutComments(mainSources.single { it.name == "PostDetailScreen.kt" }.readText())
        assertEquals(listOf("viewModel.votePoll(option, onRequireLogin)"), Regex("""[\w.]+\.votePoll\([^)]*\)""").findAll(screen).map { it.value }.toList())
        val source = withoutComments(mainSources.single { it.name == "PostDetailViewModel.kt" }.readText())
        val vote = source.substringAfter("fun votePoll(").substringBefore("private fun showVote")
        assertTrue(vote.indexOf("isLoggedIn()") in 0 until vote.indexOf("posts.votePoll("), "the session is asked before the request")
        assertTrue("pollVoting" in vote && "poll.hasVoted" in vote, "one vote at a time, none after a vote")
    }

    @Test
    fun aCancelledSheetHideNeverAppliesThePick() {

        val sheet = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/community/CommunityPickerSheet.kt").readText())
        assertTrue("invokeOnCompletion { cause -> if (cause == null) action() }" in sheet, "finish{} must check that the hide completed")
    }

    @Test
    fun writeCodeNeverLogsOrPrintsWhatThePersonWrote() {

        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")
        for (file in writeSources) {
            val hit = output.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: no logging or printing in code that handles drafts (${hit?.value})")
        }
    }

    @Test
    fun writeCodeKnowsNoCredentialsAndNoTokens() {

        val secrets = Regex("""(?i)\bpassword\b|\bCredentials\b|\baccessToken\b|\bbearer\b|\bAuthorization\b""")
        for (file in writeSources) {
            val hit = secrets.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: write code must not handle credentials or tokens (${hit?.value})")
        }
    }

    @Test
    fun theTextAFieldHoldsIsSavedByTheViewModelOnlyNeverByTheComposition() {


        for (name in listOf("CommentBar.kt", "ComposePostScreen.kt")) {
            val source = withoutComments(writeSources.single { it.name == name }.readText())
            assertFalse(Regex("""\brememberSaveable\b|\brememberTextFieldState\b""").containsMatchIn(source), "$name: the view model keeps the draft")
        }
    }

    @Test
    fun picturesComeFromThePhotoPickerAndNeedNoStoragePermission() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertFalse("READ_EXTERNAL_STORAGE" in manifest || "READ_MEDIA_IMAGES" in manifest || "MANAGE_EXTERNAL_STORAGE" in manifest, "the Photo Picker needs no permission")
        val screen = withoutComments(writeSources.single { it.name == "ComposePostScreen.kt" }.readText())
        assertTrue("PickMultipleVisualMedia" in screen && "PickVisualMedia" in screen, "pictures are picked with the Photo Picker contracts")
        assertFalse("GetContent" in screen || "OpenDocument" in screen, "no generic file chooser")
        val reader = withoutComments(writeSources.single { it.name == "ContentResolverImageReader.kt" }.readText())
        assertTrue("isPickedImageModel(" in reader, "only content addresses are opened, never a file path")
    }



    @Test
    fun everyScaffoldInTheShellDrawsTheShellSnackbarHost() {


        val scaffold = Regex("""\bScaffold\(""")
        val screens = mainSources.filter { it.name != "LoginScreen.kt" && scaffold.containsMatchIn(withoutComments(it.readText())) }
        val names = screens.map { it.name }
        for (expected in listOf("MainScreen.kt", "PostDetailScreen.kt", "ComposePostScreen.kt", "ProfileScreen.kt", "TagScreen.kt")) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
        for (file in screens) {
            assertTrue("ShellSnackbarHost(" in withoutComments(file.readText()), "${file.path}: a Scaffold needs snackbarHost = { ShellSnackbarHost() }")
        }
    }

    @Test
    fun pollingRunsOnlyWhileTheAppIsInTheForeground() {


        val callers = mainSources.filter { Regex("""\.pollWhile\w+\(""").containsMatchIn(withoutComments(it.readText())) }
        assertTrue(callers.size >= 2, "expected the shell and the notifications screen to poll, found ${callers.map { it.name }}")
        for (file in callers) {
            assertTrue("repeatOnLifecycle(Lifecycle.State.STARTED)" in withoutComments(file.readText()), "${file.path}: poll under repeatOnLifecycle(STARTED)")
        }
    }

    private val notificationSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/notifications/" in path || "/pl/hejtownik/android/ui/notifications/" in path
        }

    @Test
    fun theNotificationCodeNeverLogsAndTheScreenNeverTouchesTheRawPayload() {
        val names = notificationSources.map { it.name }
        for (expected in listOf("NotificationMapper.kt", "NotificationTargets.kt", "NotificationsViewModel.kt", "NotificationsScreen.kt", "UnreadBadgeViewModel.kt")) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")
        for (file in notificationSources) {
            val hit = output.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: no logging or printing near a notification payload (${hit?.value})")
        }


        for (file in notificationSources.filter { it.name in setOf("NotificationsViewModel.kt", "NotificationsScreen.kt", "UnreadBadgeViewModel.kt") }) {
            assertFalse(Regex("""\.raw\b|\braw\s*=""").containsMatchIn(withoutComments(file.readText())), "${file.path}: only the mapper reads a notification's raw JSON")
        }
    }

    @Test
    fun animatedContentKeysAreNotClasses() {



        val classKey = Regex("""contentKey\s*=\s*\{[^}\n]*::class""")
        for (file in mainSources) {
            assertFalse(classKey.containsMatchIn(file.readText()), "${file.path}: key AnimatedContent by a stable String, not by ::class")
        }
    }

    @Test
    fun layoutsUseLogicalDirections() {
        val absolute = Regex("""absolutePadding\(|absoluteOffset\(|Alignment\.Absolute""")
        for (file in mainSources) {
            assertFalse(absolute.containsMatchIn(file.readText()), "${file.path}: use start/end and Modifier.offset so RTL mirrors correctly")
        }
    }



    @Test
    fun aVideoPlayerIsBuiltInOneFileAndReleasedWhenItLeavesTheComposition() {




        assertEquals(listOf("RoutedPlayers.kt"), mainSources.filter { Regex("""\bExoPlayer\.Builder\(""").containsMatchIn(withoutComments(it.readText())) }.map { it.name })
        val builders = mainSources.filter { Regex("""\bplayers\.newBuilder\(""").containsMatchIn(withoutComments(it.readText())) }
        assertEquals(listOf("FilmPlayer.kt", "VideoPlayer.kt"), builders.map { it.name }.sorted())
        for (builder in builders) {
            val player = withoutComments(builder.readText())
            assertTrue(Regex("""onDispose\s*\{[^}]*\.release\(\)""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(player), "${builder.name} must release the player in onDispose")
        }
    }

    @Test
    fun nothingPlaysBeforeThePersonPressesPlay() {


        for (file in mainSources) {
            val code = withoutComments(file.readText())

            if (file.name == "VideoPlayer.kt" || file.name == "FilmPlayer.kt") continue
            assertFalse(Regex("""playWhenReady\s*=\s*true|\.play\(\)|setPlayWhenReady\(\s*true""").containsMatchIn(code), "${file.path}: only the two players may start playback")
        }
    }

    @Test
    fun aVideoIsOnlyEverPlayedFromAnHttpsAddress() {

        val mapper = withoutComments(mainSources.single { it.name == "MediaMapper.kt" }.readText())
        assertTrue(Regex("""videoUrl\(\)\?\.takeIf\(::isHejtoHttpsUrl\)\?\.httpsOrNull\(\)""").containsMatchIn(mapper), "the video file must be an https address on hejto before it reaches the player")
        val player = withoutComments(mainSources.single { it.name == "VideoPlayer.kt" }.readText())
        assertEquals(1, Regex("""MediaItem\.fromUri\(""").findAll(player).count(), "one media item, built from the address the mapper approved")
        assertTrue(Regex("""if\s*\(!videoUrl\.startsWith\("https://"\)\)""").containsMatchIn(mainSources.single { it.name == "VideoPlayer.kt" }.readText()), "VideoPlayer refuses anything that is not https itself")
        val film = mainSources.single { it.name == "FilmPlayer.kt" }.readText()
        assertTrue(Regex("""if\s*\(!videoUrl\.startsWith\("https://"\)\)""").containsMatchIn(film), "FilmPlayer refuses anything that is not https itself")
        assertEquals(1, Regex("""MediaItem\.fromUri\(""").findAll(withoutComments(film)).count(), "FilmPlayer builds one media item")
        assertTrue(Regex("""DisposableEffect""").containsMatchIn(withoutComments(film)) && "remember(videoUrl, attempt) { newFilmPlayer" !in film, "the player is built in an effect, not in remember")
    }

    @Test
    fun theLibrariesDoNotAddAWakeLockPermissionTheAppNeverUses() {


        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(Regex("""<uses-permission\s+android:name="android\.permission\.WAKE_LOCK"\s+tools:node="remove"\s*/>""").containsMatchIn(manifest), "WAKE_LOCK must be removed from the merged manifest")
        assertTrue("xmlns:tools=" in manifest)
        for (file in mainSources) {
            assertFalse("setWakeMode" in withoutComments(file.readText()), "${file.path}: with WAKE_LOCK removed, nothing may ask for a wake mode")
        }
    }



    private val embedPlayerSource: File
        get() = mainSources.single { it.name == "EmbedPlayer.kt" }

    @Test
    fun aWebViewExistsInOneFileOnly() {

        for (file in mainSources) {

            if (file.name == "EmbedPlayer.kt" || file.name == "AndroidWebLoginDriver.kt") continue
            val code = withoutComments(file.readText())
            assertFalse(Regex("""\bWebView\b|\bandroid\.webkit\b|\bWebViewClient\b|\bWebChromeClient\b|\bWebSettings\b""").containsMatchIn(code), "${file.path}: only EmbedPlayer.kt may use a web view")
        }
        assertTrue(Regex("""\bWebView\(""").containsMatchIn(withoutComments(embedPlayerSource.readText())), "EmbedPlayer.kt must be where the web view is made")
    }

    @Test
    fun nothingOfTheAppIsHandedToThePageInAWebView() {


        for (file in mainSources) {
            assertFalse("addJavascriptInterface" in file.readText(), "${file.path}: a web view must never get a JavaScript interface")
        }
        for (file in mainSources) {

            if (file.name == "AndroidWebLoginDriver.kt") continue
            assertFalse(Regex("""\bevaluateJavascript\b|\bloadData\b|\bloadDataWithBaseURL\b|\bpostUrl\b|"javascript:""").containsMatchIn(withoutComments(file.readText())), "${file.path}: a web view runs no script of ours and shows no markup of ours")
        }
    }

    @Test
    fun theWebViewLoadsOnlyTheAddressCoreBuiltFromTheVideoId() {


        val code = withoutComments(embedPlayerSource.readText())
        val loads = Regex("""\bloadUrl\((.*)\)""").findAll(code).map { it.groupValues[1].trim() }.toList()
        assertEquals(listOf("spec.embedUrl, embedRequestHeaders(spec.provider)"), loads, "EmbedPlayer.kt must load spec.embedUrl, once, and nothing else")
        for (file in mainSources) {
            if (file.name == "EmbedPlayer.kt" || file.name == "AndroidWebLoginDriver.kt") continue
            assertFalse(Regex("""\.loadUrl\(""").containsMatchIn(withoutComments(file.readText())), "${file.path}: loadUrl belongs to EmbedPlayer.kt")
            assertFalse(Regex("""\bEmbedSpec\(""").containsMatchIn(withoutComments(file.readText())), "${file.path}: an EmbedSpec comes from embedSpecOrNull, never from a constructor")
        }
        val playable = withoutComments(mainSources.single { it.name == "PlayableMedia.kt" }.readText())
        assertTrue("embedSpecOrNull(media.url)" in playable, "the player is only ever given what the allow-list made of the post's link")
    }

    @Test
    fun theWebViewIsLockedDown() {
        val code = withoutComments(embedPlayerSource.readText())
        val required = listOf(
            "allowFileAccess = false",
            "allowContentAccess = false",
            "allowFileAccessFromFileURLs = false",
            "allowUniversalAccessFromFileURLs = false",
            "mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW",
            "safeBrowsingEnabled = true",
            "setSupportMultipleWindows(false)",
            "javaScriptCanOpenWindowsAutomatically = false",
            "mediaPlaybackRequiresUserGesture = true",
            "setGeolocationEnabled(false)",
            "setAcceptThirdPartyCookies(this, false)",
        )
        for (setting in required) assertTrue(setting in code, "EmbedPlayer.kt must set: $setting")
        assertFalse(Regex("""allowFileAccess\s*=\s*true|allowContentAccess\s*=\s*true|MIXED_CONTENT_ALWAYS_ALLOW|MIXED_CONTENT_COMPATIBILITY_MODE|allowUniversalAccessFromFileURLs\s*=\s*true""").containsMatchIn(code))
        assertFalse(Regex("""onReceivedSslError[^}]*\.proceed\(\)""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(code), "a TLS error must never be clicked through")
        assertTrue(Regex("""onReceivedSslError[^}]*handler\.cancel\(\)""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(code), "a TLS error cancels the load")
        assertTrue("onRenderProcessGone" in code, "a dead renderer must be handled, or it takes the app down")
        for (callback in listOf("onJsAlert", "onJsConfirm", "onJsPrompt", "onJsBeforeUnload")) {
            val body = Regex("""override fun $callback\(.*?result\.cancel\(\)""", RegexOption.DOT_MATCHES_ALL)
            assertTrue(body.containsMatchIn(code), "$callback must cancel: the page gets no dialog")
        }
        assertTrue(
            Regex("""request\.isForMainFrame""").containsMatchIn(code) && Regex("""request\.isRedirect""").containsMatchIn(code),
            "a navigation counts as pressed only for the main frame and never for a redirect",
        )
        assertTrue("embedNavigationFor(" in code && "shouldOverrideUrlLoading" in code, "every navigation goes through embedNavigationFor")
        assertFalse(Regex("""\bIntent\b|\bstartActivity\b|\bopenUri\b""").containsMatchIn(code), "leaving the app is the caller's openExternalUrl, never an intent of the web view")
    }

    @Test
    fun theWebViewIsDestroyedAndWipedWhenItLeavesTheScreen() {
        val code = withoutComments(embedPlayerSource.readText())
        assertTrue("onRelease" in code, "the web view is released with its composable")
        val discard = code.substringAfter("private fun WebView.discard()").substringBefore("\n}\n")
        for (call in listOf("stopLoading()", "removeAllViews()", "destroy()", "clearCache(true)", "clearHistory()", "wipeWebState()", "liveEmbeds.closed()")) {
            assertTrue(call in discard, "discarding a web view must call $call")
        }
        assertTrue("liveEmbeds.opened()" in code, "an embed that starts tells the others it is alive")
        val wipe = code.substringAfter("private fun wipeWebState()").substringBefore("\n}\n")
        for (call in listOf("removeAllCookies", "flush()", "deleteAllData")) assertTrue(call in wipe, "wiping the web state must call $call")
    }

    @Test
    fun aDeviceWithoutAWebViewShowsTheFailurePanelInsteadOfCrashing() {

        val code = withoutComments(embedPlayerSource.readText())
        val creation = code.substringAfter("factory = {").substringBefore("onRelease")
        val guarded = Regex("""try\s*\{.*\bWebView\(.*\}\s*catch\s*\(e: RuntimeException\)""", RegexOption.DOT_MATCHES_ALL)
        assertTrue(guarded.containsMatchIn(creation), "the web view is created inside try { } catch (e: RuntimeException)")
        assertTrue("failed = true" in creation, "and the catch ends in the failure panel")
    }



    private val settingsSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/settings/" in path || "/pl/hejtownik/android/ui/settings/" in path
        }

    @Test
    fun theSettingsCodeNeverLogsOrPrintsAndKnowsNoTokens() {
        val names = settingsSources.map { it.name }
        for (expected in listOf("SettingsViewModel.kt", "SettingsScreen.kt", "LocalSettings.kt", "DataStoreLocalSettings.kt", "OpenSourceLicenses.kt", "LicencesScreen.kt")) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")

        val secrets = Regex("""(?i)\baccessToken\b|\bbearer\b|\bAuthorization\b|\bCredentials\b""")
        for (file in settingsSources) {
            val code = withoutComments(file.readText())
            assertTrue(output.find(code) == null, "${file.path}: no logging or printing in the settings code (${output.find(code)?.value})")
            assertTrue(secrets.find(code) == null, "${file.path}: the settings code must not touch tokens or credentials (${secrets.find(code)?.value})")
        }
    }

    @Test
    fun theSettingsStoreIsOnePrivateFileWithNothingSecretInIt() {


        val store = withoutComments(settingsSources.single { it.name == "DataStoreLocalSettings.kt" }.readText())
        assertTrue("\"hejtownik_settings\"" in store && "hejtownik_secrets" !in store)
        assertFalse(Regex("""(?i)password|token|session""").containsMatchIn(store), "the local settings file keeps no secrets")
    }

    @Test
    fun aPicturePreviewOfAnotherSiteIsLoadedOnlyThroughTheSwitch() {


        val drawing = mainSources.filter { it.name in setOf("HejtoMedia.kt", "HejtoDetailBlocks.kt") }
        assertEquals(setOf("HejtoMedia.kt", "HejtoDetailBlocks.kt"), drawing.map { it.name }.toSet())
        var seen = 0
        for (file in drawing) {
            val code = withoutComments(file.readText())
            assertFalse(Regex("""model\s*=\s*\w+\.(imageUrl|faviconUrl)""").containsMatchIn(code), "${file.path}: a preview's picture is loaded from previewPictureUrl(...), not straight from the model")
            for (line in code.lines().filter { "otherSite" in it }) {
                seen++
                assertTrue("previewPictureUrl(" in line, "${file.path}: `$line` must go through previewPictureUrl")
            }
        }
        assertTrue(seen >= 3, "the scan must reach the card's picture and icon and the link block's icon (found $seen uses)")
    }



    private val userActionSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/useractions/" in path || "/pl/hejtownik/android/ui/useractions/" in path ||
                it.name in setOf("ProfileViewModel.kt", "ProfileScreen.kt", "ProfileUiState.kt", "ProfileMapper.kt")
        }

    @Test
    fun theNoteAndReportCodeNeverLogsAndKeepsNoSecrets() {

        val names = userActionSources.map { it.name }
        for (expected in listOf("ReportViewModel.kt", "BlockedUsersViewModel.kt", "BlockedUsersStore.kt", "BlockedUsersSync.kt", "ActionRefusal.kt", "ReportSheet.kt", "NoteEditorSheet.kt", "BlockedUsersScreen.kt", "ProfileViewModel.kt")) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")
        val secrets = Regex("""(?i)\baccessToken\b|\bbearer\b|\bAuthorization\b|\bCredentials\b|\bpassword\b""")
        for (file in userActionSources) {
            val code = withoutComments(file.readText())
            assertTrue(output.find(code) == null, "${file.path}: no logging or printing near notes and reports (${output.find(code)?.value})")
            assertTrue(secrets.find(code) == null, "${file.path}: no tokens or credentials here (${secrets.find(code)?.value})")
        }
    }

    @Test
    fun aNoteOrReportTextIsNeverSavedByTheComposition() {


        val savedText = Regex("""rememberSaveable[^{]*\{\s*mutableStateOf\(\s*(""|\w*(text|Text|draft|details|note|Note)\w*)""")
        for (name in listOf("ReportSheet.kt", "NoteEditorSheet.kt")) {
            val code = withoutComments(userActionSources.single { it.name == name }.readText())
            assertFalse(savedText.containsMatchIn(code), "$name: the text is the view model's, never rememberSaveable")
            assertFalse("rememberTextFieldState" in code, "$name: no saved text field state")
        }
        for (name in listOf("ReportViewModel.kt", "BlockedUsersViewModel.kt")) {
            val code = withoutComments(userActionSources.single { it.name == name }.readText())
            assertFalse("SavedStateHandle" in code, "$name: nothing of a report is saved")
        }
    }

    @Test
    fun aSheetWithARequestInFlightCannotBeSwipedAway() {

        for (name in listOf("ReportSheet.kt", "NoteEditorSheet.kt")) {
            val code = withoutComments(userActionSources.single { it.name == name }.readText())
            assertTrue(Regex("""confirmValueChange\s*=\s*\{\s*it\s*!=\s*SheetValue\.Hidden\s*\|\|""").containsMatchIn(code), "$name: the sheet state must refuse Hidden while busy")
            assertTrue("sheetState = sheetState" in code, "$name: the sheet must use that state")
        }
    }

    @Test
    fun theAppNeverSwitchesTheServersBlockedUserFilterOff() {




        val coreMain = File(appDir.parentFile.parentFile, "core/src/commonMain")
        assertTrue(coreMain.isDirectory, "core's sources are expected at $coreMain")
        val liveReads = kotlinSources(coreMain).single { it.invariantSeparatorsPath.endsWith(LiveReadsPath) }
        assertEquals(emptyList<String>(), blockFilterViolations(withoutComments(liveReads.readText())))
        for (file in mainSources + kotlinSources(coreMain)) {
            if (file == liveReads) continue
            assertFalse("excludeBlocked" in withoutComments(file.readText()), "${file.path}: excludeBlocked* flags stay at the server's default")
        }
    }

    @Test
    fun theBlockFilterRuleBitesOnEachWayToBreakIt() {
        val good = """
            override suspend fun newestPosts(page: Int, limit: Int) = pageOf(
                "excludeBlockedUsers" to "0",
                "excludeBlockedTags" to "0",
                "excludeBlockedCommunities" to "0",
            )
            override suspend fun newestComments(page: Int, limit: Int) = pageOf("page" to "1")
        """.trimIndent()
        assertEquals(emptyList<String>(), blockFilterViolations(good))
        assertTrue(blockFilterViolations(good.replace("\"excludeBlockedTags\" to \"0\",\n", "")).isNotEmpty(), "a missing flag")
        assertTrue(blockFilterViolations(good.replace("\"excludeBlockedTags\" to \"0\"", "\"excludeBlockedTags\" to \"1\"")).isNotEmpty(), "a flag that is not 0")
        assertTrue(blockFilterViolations(good.replace("pageOf(\"page\" to \"1\")", "pageOf(\"excludeBlockedUsers\" to \"0\")")).isNotEmpty(), "a flag in another read")
        assertTrue(blockFilterViolations(good.replace("\"excludeBlockedTags\"", "\"excludeBlockedAnythingElse\"")).isNotEmpty(), "an unknown flag")
        assertTrue(blockFilterViolations(good + "\nval extra = \"excludeBlockedUsers\"").isNotEmpty(), "a repeated flag")
    }

    private fun blockFilterViolations(text: String): List<String> {
        val start = text.indexOf("override suspend fun newestPosts")
        if (start < 0) return listOf("newestPosts not found")
        val end = text.indexOf("override suspend fun ", start + 1).let { if (it < 0) text.length else it }
        val all = Regex(""""(excludeBlocked\w*)"(\s*to\s*"([^"]*)")?""").findAll(text).toList()
        val problems = mutableListOf<String>()
        val expected = listOf("excludeBlockedUsers", "excludeBlockedTags", "excludeBlockedCommunities")
        if (all.map { it.groupValues[1] }.sorted() != expected.sorted()) problems += "the flags are ${all.map { it.groupValues[1] }}, not exactly $expected"
        for (flag in all) {
            if (flag.groupValues[3] != "0") problems += "${flag.groupValues[1]} is not paired with \"0\""
            if (flag.range.first !in start until end) problems += "${flag.groupValues[1]} is outside newestPosts"
        }
        return problems
    }

    @Test
    fun theLiveReadsAreReachedOnlyFromTheLiveWatchAndTheCommandCenter() {
        val root = checkNotNull(appDir.parentFile?.parentFile)
        val files = (mainSources + File(root, "core/src").listFiles { f -> f.isDirectory && f.name.endsWith("Main") }.orEmpty().flatMap { kotlinSources(it) })
            .map { it.relativeTo(root).invariantSeparatorsPath to withoutComments(it.readText()) }
        assertTrue(files.any { it.first.endsWith(LiveReadsPath) }, "the scan must reach LiveReads.kt")
        assertEquals(emptyList<String>(), liveReadsStrays(files))
    }

    @Test
    fun theLiveReadsRuleBitesOnAStray() {
        val code = "val reads = liveReads(api) { level }"
        val ok = listOf(
            "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch/source/HejtoLiveFetcher.kt" to code,
            "android/app/src/main/kotlin/pl/hejtownik/android/commandcenter/CommandCenterSessions.kt" to "class A(val r: LiveReads)",
            "android/app/src/main/kotlin/pl/hejtownik/android/ui/commandcenter/Screen.kt" to code,
            "android/app/src/main/kotlin/pl/hejtownik/android/di/AppModule.kt" to code,
            "android/app/src/main/kotlin/pl/hejtownik/android/demo/DemoSessions.kt" to code,
        )
        assertEquals(emptyList<String>(), liveReadsStrays(ok))
        val strays = listOf(
            "android/app/src/main/kotlin/pl/hejtownik/android/feed/FeedViewModel.kt" to code,
            "core/src/commonMain/kotlin/pl/hejtownik/core/moderation/Writes.kt" to "val r = HejtoLiveReads(api, level)",
            "android/app/src/main/kotlin/pl/hejtownik/android/moderation/Reports.kt" to "private val reads: LiveReads",
        )
        assertEquals(strays.map { it.first }.sorted(), liveReadsStrays(strays))
        assertEquals(emptyList<String>(), liveReadsStrays(listOf("android/app/src/main/kotlin/pl/hejtownik/android/feed/X.kt" to "val other = liveReadsOfSomethingElse()")))
    }

    private fun liveReadsStrays(files: List<Pair<String, String>>): List<String> {
        val symbol = Regex("""\b(LiveReads|liveReads|HejtoLiveReads)\b""")
        val allowed = listOf(
            "core/src/commonMain/kotlin/pl/hejtownik/core/livewatch/",
            "android/app/src/main/kotlin/pl/hejtownik/android/commandcenter/",
            "android/app/src/main/kotlin/pl/hejtownik/android/ui/commandcenter/",
            "android/app/src/main/kotlin/pl/hejtownik/android/demo/",
        )
        return files.filter { (path, text) ->
            symbol.containsMatchIn(text) && allowed.none { path.startsWith(it) } && path != "android/app/src/main/kotlin/pl/hejtownik/android/di/AppModule.kt"
        }.map { it.first }.sorted()
    }

    @Test
    fun theMessageEntryIsWiredOnlyForALoggedInViewerOnSomeoneElsesProfile() {



        val shell = withoutComments(mainSources.single { it.name == "MainScreen.kt" }.readText())
        val entries = Regex("""\bentry<""").findAll(shell).map { it.range.first }.toList() + shell.length
        fun block(type: String): String {
            val start = shell.indexOf("entry<$type>")
            assertTrue(start >= 0, "MainScreen must have the entry<$type> block")
            return shell.substring(start, entries.first { it > start })
        }
        val profileEntry = block("UserProfile")
        val wiring = Regex("""onWriteMessage\s*=\s*if\s*\(\s*username\s*!=\s*null\s*&&\s*!""").findAll(profileEntry).count()
        assertEquals(1, wiring, "the UserProfile entry wires onWriteMessage once, for a logged-in viewer who is not the profile's owner")
        assertEquals(1, Regex("""\bonWriteMessage\b""").findAll(shell).count(), "onWriteMessage appears nowhere else in MainScreen")
        val ownTab = block("MainDestination.Profile")
        assertFalse("onWriteMessage" in ownTab, "the own profile tab never gets a message button")
        val profile = withoutComments(mainSources.single { it.name == "ProfileScreen.kt" }.readText())
        assertTrue(Regex("""onWriteMessage\?\.let""").containsMatchIn(profile), "the entry exists only when the caller gave a callback")
    }



    @Test
    fun markingAConversationReadIsAlwaysAnExplicitDecisionMadeInTheAllowedPlacesOnly() {




        val coreMain = File(appDir.parentFile.parentFile, "core/src/commonMain")
        val repositoryFile = kotlinSources(coreMain).single { it.name == "ConversationRepository.kt" }
        val repository = withoutComments(repositoryFile.readText())
        assertTrue(Regex("""suspend fun details\(uuid: String, markAsRead: Boolean\)""").containsMatchIn(repository), "details must keep markAsRead without a default")
        assertFalse(Regex("""markAsRead\s*:\s*Boolean\??\s*=""").containsMatchIn(repository), "markAsRead must never get a default value (nullable or not)")

        val allowed = setOf("ConversationViewModel.kt", "MessageReplyReceiver.kt", "MessageMarkReadReceiver.kt")

        val notificationFeedCallers = setOf("NotificationsViewModel.kt", "NotificationsScreen.kt")
        val sources = kotlinSources(coreMain) + mainSources
        assertTrue(sources.size > 50, "the scan must reach core and the app")
        for (file in sources) {
            if (file.path == repositoryFile.path) continue
            val code = withoutComments(file.readText())
            val isAllowed = file.name in allowed

            if (!isAllowed) {

                for (hit in Regex("""markAsRead""").findAll(code)) {
                    val after = code.substring(hit.range.last + 1)
                    assertTrue(Regex("""^\s*=\s*false\b""").containsMatchIn(after), "${file.path}: markAsRead is only ever written as 'markAsRead = false' outside ${allowed.joinToString()}")
                }
                assertFalse(Regex("""\.markRead\(""").containsMatchIn(code) && file.name !in notificationFeedCallers, "${file.path}: marking a conversation read is only for ${allowed.joinToString()}")
            }

            for (arguments in callArguments(code, ".details(")) {
                assertTrue(Regex("""\bmarkAsRead\s*=\s*(true|false)\b""").containsMatchIn(arguments), "${file.path}: details(...) must say 'markAsRead = true|false' by name, found '$arguments'")
            }
            if (!isAllowed) {
                for (arguments in callArguments(code, ".details(")) {
                    assertTrue(Regex("""\bmarkAsRead\s*=\s*false\b""").containsMatchIn(arguments), "${file.path}: only ${allowed.joinToString()} may read details with markAsRead = true")
                }
            }
        }
    }

    @Test
    fun onlyAUserActionAsksTheServerWhetherMessagesAreAllowed() {


        val allowed = setOf("MessagesViewModel.kt", "StartConversationViewModel.kt", "MessagingSettingsViewModel.kt")
        for (file in mainSources) {
            val code = withoutComments(file.readText())
            if (file.name in allowed) continue
            assertFalse("checkAccess" in code, "${file.path}: checkAccess is only for ${allowed.joinToString()}")
        }
    }

    private val messageSources: List<File>
        get() = mainSources.filter {
            val path = it.invariantSeparatorsPath
            "/pl/hejtownik/android/messages/" in path || "/pl/hejtownik/android/ui/messages/" in path
        }

    private val PICTURES_FILE = "MessagePictures.kt"

    private val messageScreens = listOf("MessagesScreen.kt", "ConversationScreen.kt", "NewConversationScreen.kt", "StartConversationScreen.kt")

    @Test
    fun theMessageCodeIsScannedAtAll() {
        val names = messageSources.map { it.name }
        for (expected in listOf("MessagesViewModel.kt", "ConversationViewModel.kt", "StartConversationViewModel.kt", "NewConversationViewModel.kt", "MessageMapper.kt", "MessageText.kt") + messageScreens) {
            assertTrue(expected in names, "the scan must reach $expected")
        }
    }

    @Test
    fun messageCodeNeverLogsPrintsOrPutsATextIntoAString() {

        val output = Regex("""\bLog\.\w+\(|\bprintln\(|\bprint\(|\bTimber\b|\blogger\b|\.log\(|printStackTrace""")
        val textInATemplate = Regex(""""[^"\n]*\$\{?\s*(text|content|excerpt|draft|body|markdown|full)\b""")
        for (file in messageSources) {
            val code = withoutComments(file.readText())
            val hit = output.find(code)
            assertTrue(hit == null, "${file.path}: no logging or printing in message code (${hit?.value})")
            val template = textInATemplate.find(code)
            assertTrue(template == null, "${file.path}: a message text must not be interpolated into a string (${template?.value})")
        }
    }

    @Test
    fun messageCodeNeverRendersHtmlOrOpensAWebViewOrReachesTheNetworkItself() {


        val forbidden = Regex("""\bfromHtml\b|\bHtml\.|\bWebView\b|\bcoil3\b|\bAsyncImage\b|\bImageRequest\b|\bHttpClient\b|\bio\.ktor\b|\bURL\(|\bopenConnection\b""")

        for (file in messageSources.filter { it.name != PICTURES_FILE }) {
            val hit = forbidden.find(withoutComments(file.readText()))
            assertTrue(hit == null, "${file.path}: message code makes no request and renders no HTML (${hit?.value})")
        }
        val pictures = withoutComments(messageSources.single { it.name == PICTURES_FILE }.readText())
        val stillForbidden = Regex("""fromHtml|Html\.|WebView|ImageRequest|HttpClient|io\.ktor|URL\(|openConnection""")
        assertTrue(stillForbidden.find(pictures) == null, "$PICTURES_FILE only draws pictures: no request of its own, no HTML, no WebView")
        for (file in kotlinSources(File(designSystemDir, "src/main"))) {
            val code = withoutComments(file.readText())
            assertFalse(Regex("""imageTransformer\s*=|ImageTransformerImpl|Coil3ImageTransformer""").containsMatchIn(code), "${file.path}: the Markdown must keep the renderer's no-image default")
        }
    }

    @Test
    fun aPictureInAMessageComesOnlyFromAHejtoAddressOrAPickedContentAddress() {



        val pictures = withoutComments(messageSources.single { it.name == PICTURES_FILE }.readText())
        assertTrue("imageLoader = pictures.loader" in pictures, "a picked picture is drawn by the picked-image loader")
        assertTrue("createPickedImageLoader(" in pictures, "the picked-image loader is the one that only opens content addresses")
        assertEquals(3, Regex("""AsyncImage\(""").findAll(pictures).count(), "the three pictures the file draws")
        assertEquals(2, Regex("""imageLoader = pictures\.loader""").findAll(pictures).count(), "the two local ones go through the picked-image loader")
        val mapper = withoutComments(messageSources.single { it.name == "MessageMapper.kt" }.readText())
        assertEquals(3, Regex("""hejtoImageOrNull\(\)""").findAll(mapper).count(), "the avatar, the thumbnail and the large size pass hejtoImageOrNull")
        val others = messageSources.filter { it.name != PICTURES_FILE }.filter { Regex("""AsyncImage|coil3""").containsMatchIn(withoutComments(it.readText())) }
        assertTrue(others.isEmpty(), "Coil only in $PICTURES_FILE, found in ${others.map { it.name }}")
    }

    @Test
    fun aLinkInAMessageIsOpenedOnlyAfterTheDecisionAndTheConfirmation() {


        val code = withoutComments(messageSources.single { it.name == "ConversationScreen.kt" }.readText())
        assertTrue("HejtoMarkdown(" in code && "decideMessageLink(" in code, "ConversationScreen: taps go through decideMessageLink")
        assertTrue("LinkConfirmDialog(" in code, "ConversationScreen: other sites ask first")
        for (file in messageSources) {
            assertFalse(Regex("""\.openUri\(""").containsMatchIn(withoutComments(file.readText())), "${file.path}: never open a URL directly")
        }
    }

    @Test
    fun everyMessageScreenIsSecureThroughTheOneHelperAndReleaseKeepsItOn() {



        for (name in messageScreens) {
            val code = withoutComments(messageSources.single { it.name == name }.readText())
            assertTrue("SecureMessagesWindow()" in code, "$name must keep its window secure")
        }
        val helper = withoutComments(messageSources.single { it.name == "SecureMessagesWindow.kt" }.readText())
        assertTrue(Regex("""SecureWindowWhile\(\s*messagesAreSecure\(""").containsMatchIn(helper), "the helper goes through SecureWindowWhile with the build's policy")
        for (file in mainSources) {
            if (file.name == "SecureWindow.kt") continue
            assertFalse("FLAG_SECURE" in withoutComments(file.readText()), "${file.path}: FLAG_SECURE is set in SecureWindow.kt only")
        }
        val release = File(appDir, "src/release/kotlin/pl/hejtownik/android/messages/MessageWindowPolicy.kt")
        val debug = File(appDir, "src/debug/kotlin/pl/hejtownik/android/messages/MessageWindowPolicy.kt")
        assertTrue(release.isFile && debug.isFile, "each build type defines messagesAreSecure")
        assertTrue(Regex("""fun messagesAreSecure\([^)]*\)\s*:\s*Boolean\s*=\s*true\b""").containsMatchIn(withoutComments(release.readText())), "release is always secure")
        val debugPolicy = withoutComments(debug.readText())
        assertTrue(
            Regex("""return\s*!File\(\w+,\s*FAKE_MESSAGING_FLAG\)\.exists\(\)""").containsMatchIn(debugPolicy),
            "debug is insecure only while the made-up-data marker file exists",
        )
        assertFalse(Regex("""fun messagesAreSecure\([^)]*\)[^{=]*=\s*false""").containsMatchIn(debugPolicy), "debug has no unconditional opt-out")
        assertFalse(mainSources.any { Regex("""\bfun messagesAreSecure\b""").containsMatchIn(withoutComments(it.readText())) }, "main defines no policy of its own")
    }

    @Test
    fun theDebugFakeEndpointLivesOnlyInTheDebugSourceSetAndNeverReachesRelease() {
        val debugFiles = kotlinSources(File(appDir, "src/debug"))
        assertTrue(debugFiles.any { it.name == "FakeMessagingEndpoint.kt" }, "the fake endpoint is in src/debug")
        for (dir in listOf("src/main", "src/release", "src/github", "src/play")) {
            for (file in kotlinSources(File(appDir, dir))) {
                assertFalse("FakeMessagingEndpoint" in file.readText(), "${file.path}: release code must not know the fake")
            }
        }

        val hook = withoutComments(File(appDir, "src/release/kotlin/pl/hejtownik/android/di/DebugModules.kt").readText())
        assertTrue(Regex("""fun debugModules\([^)]*\)[^=]*=\s*emptyList\(\)""").containsMatchIn(hook), "release adds no debug module")
    }

    @Test
    fun thePickerOfANewConversationWritesNoSearchHistory() {

        for (name in listOf("NewConversationViewModel.kt", "NewConversationScreen.kt")) {
            val code = withoutComments(messageSources.single { it.name == name }.readText())
            assertFalse(Regex("""SearchHistoryStore|RecentSearches|DataStoreSearchHistory|\bhistory\b""").containsMatchIn(code), "$name: no search history")
        }
    }

    @Test
    fun messageViewModelsAndScreensKeepNoTextInSavedState() {
        for (file in messageSources.filter { it.name.endsWith("ViewModel.kt") || "/ui/messages/" in it.invariantSeparatorsPath }) {
            val code = withoutComments(file.readText())
            assertFalse(Regex("""\bSavedStateHandle\b|\brememberSaveable\b|\brememberTextFieldState\b""").containsMatchIn(code), "${file.path}: a draft or a message lives in memory only")
        }
    }

    private fun callArguments(code: String, opening: String): List<String> {
        val found = mutableListOf<String>()
        var from = code.indexOf(opening)
        while (from >= 0) {
            var depth = 1
            var i = from + opening.length
            while (i < code.length && depth > 0) {
                if (code[i] == '(') depth++ else if (code[i] == ')') depth--
                i++
            }
            found += code.substring(from + opening.length, maxOf(from + opening.length, i - 1))
            from = code.indexOf(opening, i)
        }
        return found
    }



    private val repoRoot: File get() = checkNotNull(checkNotNull(appDir.parentFile).parentFile)

    @Test
    fun theManifestAsksForNothingButTheInternet() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        val declared = Regex("""<uses-permission\s+android:name="([^"]+)"([^>]*)/>""").findAll(manifest)
            .filter { "tools:node=\"remove\"" !in it.groupValues[2] }.map { it.groupValues[1] }.toSet()


        assertEquals(
            setOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE", "android.permission.POST_NOTIFICATIONS", "android.permission.WRITE_EXTERNAL_STORAGE"),
            declared,
            "the app's own permissions: the internet, the notifications and (Android 9 only) saving to the gallery (docs/release.md)",
        )
        assertTrue(
            Regex("""android\.permission\.WRITE_EXTERNAL_STORAGE"\s+android:maxSdkVersion="28"""").containsMatchIn(manifest),
            "WRITE_EXTERNAL_STORAGE is declared up to API 28 only: MediaStore needs no permission from Android 10",
        )
        for (forbidden in listOf("SYSTEM_ALERT_WINDOW", "WAKE_LOCK", "READ_CONTACTS", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "CAMERA", "RECORD_AUDIO", "READ_PHONE_STATE", "FOREGROUND_SERVICE", "REQUEST_INSTALL_PACKAGES", "QUERY_ALL_PACKAGES")) {
            assertFalse(Regex("""<uses-permission[^>]*android\.permission\.$forbidden"[^>]*>""").findAll(manifest).any { "tools:node=\"remove\"" !in it.value }, "$forbidden must not be requested")
        }


        val ownReceivers = setOf(".messages.MessageReplyReceiver", ".messages.MessageMarkReadReceiver", ".quests.widget.QuestWidgetProvider")
        for (element in Regex("""<(service|receiver|provider)\b[^>]*>""").findAll(manifest)) {
            val ours = element.groupValues[1] == "receiver" && ownReceivers.any { """android:name="$it"""" in element.value }
            assertTrue("tools:node=\"remove\"" in element.value || ours, "no component of our own beyond the activities, the notification receivers and the widget receiver (a new one needs a review): ${element.value}")
            if (ours) assertTrue("""android:exported="false"""" in element.value, "our receivers are never exported: ${element.value}")
        }
        assertEquals(setOf(".MainActivity", ".ConversationActivity", ".NotificationTargetActivity"), Regex("""<activity\s+android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet())
    }

    @Test
    fun theQuestWidgetReceiverIsTheOneAppWidgetProviderAndItsExportAndFilterArePinned() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        val receivers = Regex("""<receiver\b[^>]*android:name="\.quests\.widget\.QuestWidgetProvider"[^>]*>(.*?)</receiver>""", RegexOption.DOT_MATCHES_ALL).findAll(manifest).toList()
        assertEquals(1, receivers.size, "exactly one receiver for the widget")
        val element = receivers.single().value
        assertTrue("""android:exported="false"""" in element, "the widget's receiver is not exported: the system delivers its update broadcasts itself")
        val actions = Regex("""<action\s+android:name="([^"]+)"\s*/>""").findAll(element).map { it.groupValues[1] }.toList()
        assertEquals(listOf("android.appwidget.action.APPWIDGET_UPDATE"), actions, "the one filter is the system's update action")
        assertTrue("""android:resource="@xml/quest_widget_info"""" in element && """android:name="android.appwidget.provider"""" in element)
        assertEquals(1, Regex("""android\.appwidget\.provider""").findAll(manifest).count(), "one widget provider in the manifest")
    }

    @Test
    fun theMainActivityTakesSharedPlainTextThroughOneExactFilterAndNothingElseIsExported() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText().replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "")
        val activity = Regex("""<activity\b[^>]*android:name="\.MainActivity"[^>]*>(.*?)</activity>""", RegexOption.DOT_MATCHES_ALL).find(manifest)
        assertTrue(activity != null, "MainActivity is declared with filters")
        assertTrue("""android:exported="true"""" in activity.value.substringBefore(">"), "MainActivity stays the one exported activity")
        val filters = Regex("""<intent-filter>(.*?)</intent-filter>""", RegexOption.DOT_MATCHES_ALL).findAll(activity.groupValues[1]).map { it.groupValues[1] }.toList()
        assertEquals(2, filters.size, "the launcher and the share filter")
        fun elements(filter: String, tag: String) = Regex("""<$tag\b[^>]*/>""").findAll(filter).map { it.value.replace(Regex("""\s+"""), " ") }.toList()
        val share = filters.single { "android.intent.action.SEND" in it }
        assertEquals(listOf("""<action android:name="android.intent.action.SEND" />"""), elements(share, "action"), "SEND only: no SEND_MULTIPLE, no VIEW")
        assertEquals(listOf("""<category android:name="android.intent.category.DEFAULT" />"""), elements(share, "category"))
        assertEquals(listOf("""<data android:mimeType="text/plain" />"""), elements(share, "data"), "text/plain only: no image, no stream, no scheme, no host")
        val launcher = filters.single { "android.intent.action.MAIN" in it }
        assertEquals(listOf("""<category android:name="android.intent.category.LAUNCHER" />"""), elements(launcher, "category"))
        assertEquals(1, Regex("""android\.intent\.action\.SEND""").findAll(manifest).count(), "one SEND filter in the whole manifest")
        assertFalse("SEND_MULTIPLE" in manifest || "android.intent.action.VIEW" in manifest || "android:scheme" in manifest || "android:host" in manifest, "no other way in from another app")
        for (other in listOf(".ConversationActivity", ".NotificationTargetActivity")) {
            val element = Regex("""<activity\b[^>]*android:name="${Regex.escape(other)}"[^>]*?/?>""", RegexOption.DOT_MATCHES_ALL).find(manifest)?.value
            assertTrue(element != null && """android:exported="false"""" in element, "$other stays not exported")
        }
    }

    @Test
    fun theReleaseBuildIsMinifiedShrunkAndNotDebuggable() {
        val gradle = withoutComments(File(appDir, "build.gradle.kts").readText())
        val release = gradle.substringAfter("buildTypes {").substringBefore("\n    }\n")
        assertTrue(Regex("""isMinifyEnabled\s*=\s*true""").containsMatchIn(release), "R8 minification must stay on in release")
        assertTrue(Regex("""isShrinkResources\s*=\s*true""").containsMatchIn(release), "resource shrinking must stay on in release")
        assertTrue(Regex("""isDebuggable\s*=\s*false""").containsMatchIn(release), "release must not be debuggable")
        assertTrue("proguard-rules.pro" in release, "the app's own R8 rules must be wired in")
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertFalse("android:debuggable" in manifest, "debuggable is decided by the build type, never by the manifest")
        assertFalse("""android:usesCleartextTraffic="true"""" in manifest)
    }

    @Test
    fun releaseBuildsRemoveLoggingAndKeepTheSavedBackStackReadable() {
        val rules = File(appDir, "proguard-rules.pro").readText()
        assertTrue(Regex("""-assumenosideeffects\s+class\s+android\.util\.Log""").containsMatchIn(rules), "android.util.Log calls are stripped in release")
        assertTrue("androidx.navigation3.runtime.NavKey" in rules, "NavKey classes keep their names (the saved back stack finds them by name)")
        for (file in mainSources) {
            val code = withoutComments(file.readText())
            assertFalse(Regex("""\bandroid\.util\.Log\b|\bprintln\(|\bprintStackTrace\(""").containsMatchIn(code), "${file.path}: the app does not log")
        }
    }

    @Test
    fun theNetworkSecurityConfigBlocksCleartextAndTrustsOnlyTheSystem() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue("""android:networkSecurityConfig="@xml/network_security_config"""" in manifest)
        val config = File(appDir, "src/main/res/xml/network_security_config.xml").readText()
        assertTrue("""cleartextTrafficPermitted="false"""" in config && """cleartextTrafficPermitted="true"""" !in config)
        assertTrue("""<certificates src="system" />""" in config && """src="user"""" !in config, "only the system certificate authorities are trusted")
        assertFalse("<domain-config" in config, "no per-domain exceptions")
    }

    @Test
    fun theSigningSecretsAreNeverInTheRepository() {
        val gradle = File(appDir, "build.gradle.kts").readText()
        assertFalse(Regex("""(storePassword|keyPassword)\s*=\s*"""").containsMatchIn(gradle), "no password literal in the build file")
        assertTrue("HEJTO_KEYSTORE_PASSWORD" in gradle && "keystore.properties" in gradle, "the secrets come from the environment or keystore.properties")
        val ignore = File(repoRoot, ".gitignore").readText().lines().map { it.trim() }
        for (pattern in listOf("keystore.properties", "*.keystore", "*.jks")) assertTrue(pattern in ignore, ".gitignore must list $pattern")


        val tracked: List<String> = runCatching {
            val process = ProcessBuilder("git", "-C", repoRoot.absolutePath, "ls-files").redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { output }
            output.lines().filter { it.isNotBlank() }
        }.getOrElse {
            val skipped = setOf(".git", ".worktrees", "build", ".gradle", ".kotlin", ".idea", "node_modules")
            repoRoot.walkTopDown().onEnter { it.name !in skipped }.filter { it.isFile }.map { it.relativeTo(repoRoot).invariantSeparatorsPath }.toList()
        }
        assertTrue(tracked.size > 100 && "gradle/app-version.properties" in tracked, "the list of tracked files was not read (${tracked.size} entries)")
        val leaked = tracked.filter { path ->
            val name = path.substringAfterLast('/')
            name.substringAfterLast('.', "") in setOf("jks", "keystore", "p12", "pfx") || name == "keystore.properties"
        }
        assertEquals(emptyList(), leaked, "a keystore or a keystore.properties lies in the repository tree")
    }

    @Test
    fun theVersionLivesInOnePlace() {
        val gradle = File(appDir, "build.gradle.kts").readText()
        assertFalse(Regex("""(?m)^\s*versionName\s*=\s*"""").containsMatchIn(gradle), "versionName comes from gradle/app-version.properties")
        assertFalse(Regex("""versionCode\s*=\s*\d""").containsMatchIn(gradle), "versionCode is derived, not typed")
        val version = File(repoRoot, "gradle/app-version.properties").readText()
        assertTrue(Regex("""(?m)^versionName=\d+\.\d+\.\d+$""").containsMatchIn(version))
        val changelog = File(repoRoot, "CHANGELOG.md").readText()
        val name = Regex("""(?m)^versionName=(\S+)$""").find(version)!!.groupValues[1]
        assertTrue("## [$name]" in changelog, "CHANGELOG.md has no section for $name")
    }

    @Test
    fun theVersionCodeIsDerivedFromTheVersionNameByOneDocumentedRule() {
        val gradle = withoutComments(File(appDir, "build.gradle.kts").readText())
        assertTrue("parts[0] * 10_000 + parts[1] * 100 + parts[2]" in gradle, "versionCode = MAJOR * 10000 + MINOR * 100 + PATCH")
        assertTrue(Regex("""parts\[1\]\s*<\s*100\s*&&\s*parts\[2\]\s*<\s*100""").containsMatchIn(gradle), "MINOR and PATCH are bounded so the code never goes backwards")
        val name = Regex("""(?m)^versionName=(\d+)\.(\d+)\.(\d+)$""").find(File(repoRoot, "gradle/app-version.properties").readText())!!.groupValues
        val code = name[1].toInt() * 10_000 + name[2].toInt() * 100 + name[3].toInt()
        assertTrue(code in 1..Int.MAX_VALUE)
        val doc = File(repoRoot, "docs/release.md").readText()
        assertTrue("0.1.0 is 100" in doc, "docs/release.md states the rule with its example")
    }

    @Test
    fun theLauncherIconIsAdaptiveWithAThemedLayerAndTheSplashScreenIsWired() {
        val manifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue("""android:icon="@mipmap/ic_launcher"""" in manifest && """android:roundIcon="@mipmap/ic_launcher_round"""" in manifest)
        for (name in listOf("ic_launcher.xml", "ic_launcher_round.xml")) {
            val icon = File(appDir, "src/main/res/mipmap-anydpi/$name").readText()
            assertTrue("<background" in icon && "<foreground" in icon, "$name needs a background and a foreground layer")
            assertTrue("@drawable/ic_launcher_background" in icon && "@drawable/ic_launcher_foreground" in icon, "$name wires the background and the foreground")
        }
        for (name in listOf("drawable/ic_launcher_background.xml", "drawable-nodpi/ic_launcher_foreground.png", "drawable-nodpi/ic_splash_mark.png")) {
            assertTrue(File(appDir, "src/main/res/$name").isFile, "$name exists")
        }
        assertTrue("""android:theme="@style/Theme.Hejtownik.Starting"""" in manifest, "the activity starts in the splash theme")
        val themes = File(appDir, "src/main/res/values/themes.xml").readText()
        assertTrue("@drawable/ic_splash_mark" in themes && "windowSplashScreenBackground" in themes, "the splash has its icon and its background")
        assertTrue("postSplashScreenTheme" in themes && "@color/window_background" in themes, "the splash uses the first-frame colour and hands over to the app theme")
        assertTrue("installSplashScreen()" in File(appDir, "src/main/kotlin/pl/hejtownik/android/MainActivity.kt").readText())
    }

    @Test
    fun theAboutScreenSaysTheAppIsUnofficialAndLinksThePrivacyPolicy() {
        val strings = File(appDir, "src/main/res/values/strings.xml").readText()
        val statement = Regex("""<string name="about_unofficial_body">([^<]*)</string>""").find(strings)?.groupValues?.get(1).orEmpty()
        assertTrue("nieoficjalnym klientem" in statement && "nie jest powiązany" in statement.lowercase(), "the unofficial-client statement")
        val about = withoutComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/settings/AboutScreen.kt").readText())
        assertTrue("PRIVACY_POLICY_URL" in about && "openExternalUrl(" in about, "links open through the scheme allow-list")
        assertTrue("jest **nieoficjalnym** klientem" in File(repoRoot, "PRIVACY.md").readText(), "PRIVACY.md says it too, in Polish")
    }
}
