package pl.hejtownik.android.settings

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoreGuideTest {

    @Test
    fun cutsTheTextIntoTitleCategoriesEntriesBodiesCalloutsAndSources() {
        val text = """
            # Tytuł

            Wstęp.

            ## Pierwsza

            ### Wpis

            Akapit z **pogrubieniem**.
            - punkt
            - drugi

            **Ciekawostka:** Coś ciekawego.

            Źródło: wiki. Status: potwierdzone.

            Źródła: różne.
        """.trimIndent()

        assertEquals(
            listOf(
                LoreBlock.Title("Tytuł"),
                LoreBlock.Body("Wstęp."),
                LoreBlock.Category("Pierwsza"),
                LoreBlock.Entry("Wpis"),
                LoreBlock.Body("Akapit z **pogrubieniem**.\n- punkt\n- drugi"),
                LoreBlock.Callout("Coś ciekawego."),
                LoreBlock.Source("Źródło: wiki. Status: potwierdzone."),
                LoreBlock.Sources("Źródła: różne."),
            ),
            parseLoreGuide(text),
        )
    }

    @Test
    fun anOptionalNoteIsLiftedOutOfAnEntryAndOutOfTheIntro() {
        val library = buildLoreLibrary(
            parseLoreGuide(
                """
                # T

                Krótki wstęp.

                **Informacja:** Dłuższe objaśnienie wstępu.

                ## A

                ### Z notką

                Tekst.

                **Informacja:** Uwaga na marginesie.

                Źródło: x. Status: y.

                ### Bez notki

                Tekst.

                Źródło: x. Status: y.
                """.trimIndent(),
            ),
        )

        assertEquals(listOf(LoreBlock.Body("Krótki wstęp.")), library.intro)
        assertEquals("Dłuższe objaśnienie wstępu.", library.introNote)
        val (withNote, without) = library.categories.single().entries
        assertEquals("Uwaga na marginesie.", withNote.note)
        assertEquals(listOf(LoreBlock.Body("Tekst."), LoreBlock.Source("Źródło: x. Status: y.")), withNote.blocks)
        assertNull(without.note)
        assertNull(buildLoreLibrary(parseLoreGuide("# T\n\n## A\n\n### E\n\nTekst.")).introNote)
    }

    @Test
    fun theTextOfANoteIsSearchedLikeTheTextOfTheEntry() {
        val library = buildLoreLibrary(
            parseLoreGuide("# T\n\n## A\n\n### Wpis\n\nTekst.\n\n**Informacja:** Gadu-Gadu na orbicie.\n\nŹródło: x. Status: y."),
        )
        assertEquals(listOf("Wpis"), library.search("orbicie").flatMap { c -> c.entries.map { it.title } })
    }

    @Test
    fun windowsLineEndingsAndRunsOfBlankLinesMakeNoDifference() {
        val text = "# T\r\n\r\n\r\n\r\n## A\r\n\r\n### B\r\n\r\n**Ciekawostka:** C\r\n"
        assertEquals(
            listOf(LoreBlock.Title("T"), LoreBlock.Category("A"), LoreBlock.Entry("B"), LoreBlock.Callout("C")),
            parseLoreGuide(text),
        )
    }

    @Test
    fun anEmptyTextIsNoBlocks() {
        assertEquals(emptyList<LoreBlock>(), parseLoreGuide(" \n\n"))
    }

    @Test
    fun groupsEntriesIntoCategoriesWithAnIntroAndAClosingLine() {
        val library = buildLoreLibrary(
            parseLoreGuide(
                """
                # T

                Wstęp.

                ## A

                ### a1

                Tekst a1.

                Źródło: x.

                ### a2

                Tekst a2.

                ## B

                ### b1

                Tekst b1.

                Źródła: wszystkie.
                """.trimIndent(),
            ),
        )

        assertEquals("T", library.title)
        assertEquals(listOf(LoreBlock.Body("Wstęp.")), library.intro)
        assertEquals(listOf("A", "B"), library.categories.map { it.name })
        assertEquals(listOf("a1", "a2"), library.categories[0].entries.map { it.title })
        assertEquals(
            listOf(LoreBlock.Body("Tekst a1."), LoreBlock.Source("Źródło: x.")),
            library.categories[0].entries[0].blocks,
        )
        assertEquals(LoreBlock.Sources("Źródła: wszystkie."), library.closing)
    }

    @Test
    fun searchIgnoresCaseAndPolishLettersAndKeepsOnlyMatchingEntries() {
        val library = buildLoreLibrary(
            parseLoreGuide(
                """
                # T

                ## Postacie

                ### Lech Wałęsa na Wykopie

                Mikroblog i AMA.

                ### Piotr Chmolowski

                Założyciel.

                ## Słownik

                ### Pioruny

                Odpowiednik plusów.
                """.trimIndent(),
            ),
        )

        assertEquals(library.categories, library.search("  "), "a blank query shows everything")
        val found = library.search("WALESA")
        assertEquals(listOf("Postacie"), found.map { it.name })
        assertEquals(listOf("Lech Wałęsa na Wykopie"), found.single().entries.map { it.title })

        assertEquals(listOf("Pioruny"), library.search("odpowiednik PLUSÓW").flatMap { c -> c.entries.map { it.title } })
        assertEquals(emptyList<LoreCategory>(), library.search("hajto"))
        assertEquals("walesa", foldForSearch("Wałęsa"))
    }

    @Test
    fun searchMatchesWordStemsSoPolishEndingsDoNotMatter() {
        val library = buildLoreLibrary(
            parseLoreGuide(
                """
                # T

                ## Postacie

                ### AMA Lecha Wałęsy

                Odpowiadał na pytania.

                ### Tomasz Hajto

                Były piłkarz.
                """.trimIndent(),
            ),
        )
        fun titles(query: String) = library.search(query).flatMap { c -> c.entries.map { it.title } }

        assertEquals(listOf("AMA Lecha Wałęsy"), titles("walesa"))
        assertEquals(listOf("AMA Lecha Wałęsy"), titles("Wałęsie"))
        assertEquals(listOf("AMA Lecha Wałęsy"), titles("pytań"), "a stem is a prefix of the query word, minimum four letters")
        assertEquals(listOf("Tomasz Hajto"), titles("hajty"))
        assertEquals(listOf("Tomasz Hajto"), titles("haj"))
        assertEquals("wale", stemOf("walesa"))
        assertEquals("hajt", stemOf("hajto"))
        assertEquals("ama", stemOf("ama"))
        assertEquals("slow", stemOf("slow"))
        assertEquals("slown", stemOf("slownik"))
    }

    @Test
    fun searchSplitsOnAnyWhitespaceAndTreatsRegexCharactersAsPlainPunctuation() {
        val library = buildLoreLibrary(
            parseLoreGuide("# T\n\n## A\n\n### Lech Wałęsa\n\nMikroblog (około 54 tysięcy wpisów).\n\nŹródło: x. Status: y."),
        )
        fun titles(query: String) = library.search(query).flatMap { c -> c.entries.map { it.title } }

        assertEquals(listOf("Lech Wałęsa"), titles("lech\twalesa"))
        assertEquals(listOf("Lech Wałęsa"), titles("lech\n  walesa"))
        assertEquals(listOf("Lech Wałęsa"), titles("lech.*"), "the characters of a regex are punctuation, not a pattern")
        assertEquals(listOf("Lech Wałęsa"), titles("(mikroblog)"))
        for (query in listOf(".*", "(", "[", "\\", "+?", "$^")) assertEquals(emptyList<LoreCategory>(), library.search(query), "query: $query")
    }

    @Test
    fun searchLooksAtTheCategoryNameButNotAtTheSourceLine() {
        val library = buildLoreLibrary(
            parseLoreGuide(
                """
                # T

                ## Uniwersa

                ### Jeden

                Treść jeden.

                Źródło: Wikipedia. Status: potwierdzone.

                ## Słownik

                ### Dwa

                Treść dwa.

                Źródło: Wikipedia. Status: potwierdzone.
                """.trimIndent(),
            ),
        )
        fun titles(query: String) = library.search(query).flatMap { c -> c.entries.map { it.title } }

        assertEquals(listOf("Jeden"), titles("Uniwersa"))
        assertEquals(listOf("Jeden"), titles("uniwersum"), "the stem of Uniwersum also matches the category Uniwersa")
        assertEquals(listOf("Dwa"), titles("Slownik"))
        assertEquals(emptyList<String>(), titles("Wikipedia"), "the source line is not searched")
        assertEquals(emptyList<String>(), titles("status"))

        val marked = buildLoreLibrary(parseLoreGuide("# T\n\n## A\n\n### E\n\n**pogrubione** i *kursywa*\n- punkt\n\nŹródło: x. Status: y."))
        assertEquals(listOf("E"), marked.search("pogrubione").flatMap { c -> c.entries.map { it.title } })
        assertEquals(emptyList<LoreCategory>(), marked.search("**"))
    }

    @Test
    fun theShippedGuideIsTheDocAndNothingElse() {
        val doc = File(requiredProperty("lore.doc")).readBytes()
        val asset = File(requiredProperty("lore.asset")).readBytes()
        assertTrue(doc.contentEquals(asset), "the asset must be a byte-for-byte copy of docs/lore/lore-guide.pl.md")
        assertTrue(LORE_GUIDE_ASSET.endsWith("lore-guide.pl.md"))
    }

    @Test
    fun theRealGuideHasTheFourteenCategoriesAndEveryEntryHasTextAndASourceWithAStatus() {
        val blocks = parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8))

        assertIs<LoreBlock.Title>(blocks.first())
        assertIs<LoreBlock.Sources>(blocks.last())
        assertTrue(blocks.last().let { it as LoreBlock.Sources }.text.startsWith("Źródła"))

        blocks.zipWithNext().filter { (a, _) -> a is LoreBlock.Category }.forEach { (a, b) ->
            assertIs<LoreBlock.Entry>(b, "text right under the category ${(a as LoreBlock.Category).text} would never be shown")
        }

        val library = buildLoreLibrary(blocks)
        assertEquals(
            listOf(
                "Pochodzenie", "Historia polskiego internetu", "Wykop: historia i zasady", "Postacie", "Pasty i memy", "Uniwersa",
                "Słownik", "Rangi i oznaczenia", "Tagi i oznaczenia treści", "Społeczności Hejto", "Wydarzenia i akcje",
                "Obyczaje i kultura", "Funkcje serwisu", "Hejtownik i jego tajemnice",
            ),
            library.categories.map { it.name },
        )
        assertTrue(library.intro.isNotEmpty(), "the guide opens with an intro")
        assertEquals(blocks.count { it is LoreBlock.Entry }, library.categories.sumOf { it.entries.size })
        assertTrue(library.categories.sumOf { it.entries.size } >= 250, "the library is meant to be large (at least 250 entries)")

        val titles = library.categories.flatMap { it.entries }.map { it.title }
        assertEquals(titles.size, titles.toSet().size, "an entry title appears twice (it is a list key)")
        library.categories.forEach { category ->
            assertTrue(category.entries.isNotEmpty(), "empty category ${category.name}")
            category.entries.forEach { entry ->
                assertTrue(entry.blocks.any { it is LoreBlock.Body }, "no text in ${entry.title}")
                assertTrue(entry.blocks.count { it is LoreBlock.Callout } <= 1, "more than one callout in ${entry.title}")
                val source = entry.blocks.filterIsInstance<LoreBlock.Source>()
                assertEquals(1, source.size, "exactly one source line in ${entry.title}")
                assertTrue("Status:" in source.single().text, "no status in the source line of ${entry.title}")
                assertIs<LoreBlock.Source>(entry.blocks.last(), "the source line closes ${entry.title}")

                val callout = entry.blocks.indexOfFirst { it is LoreBlock.Callout }
                if (callout >= 0) {
                    assertEquals(entry.blocks.lastIndex - 1, callout, "only the source line may follow the callout of ${entry.title}")
                }
                assertFalse('\n' in entry.title || '\r' in entry.title, "a title is one line: ${entry.title}")
            }
        }
    }

    @Test
    fun theLongIntroductionAndTheSideRemarksOfTheRealGuideAreNotes() {
        val text = File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)
        val library = buildLoreLibrary(parseLoreGuide(text))
        assertFalse("**Ciekawostka:**" in text, "the side remarks are notes now")
        assertTrue(library.intro.filterIsInstance<LoreBlock.Body>().all { it.markdown.length <= 160 }, "the opening line is one short sentence or two")
        val legend = library.intro.filterIsInstance<LoreBlock.Body>().joinToString(" ") { it.markdown }
        assertTrue("potwierdzone" in legend && "historia społeczności" in legend && "niezweryfikowane" in legend, "the statuses are explained in one visible line: $legend")
        assertTrue(library.introNote.orEmpty().length in 100..400, "the long introduction is the guide's note: ${library.introNote}")
        val notes = library.categories.flatMap { it.entries }.mapNotNull { it.note }
        assertTrue(notes.size >= 9, "the nine remarks of the entries became notes: ${notes.size}")
        notes.forEach { assertTrue(it.length <= 300 && '\n' !in it, "a note is a few sentences in one paragraph: $it") }
        assertTrue(library.categories.flatMap { it.entries }.count { it.note == null } > 300, "most entries have no note")
    }

    @Test
    fun everyEntryHasAUniqueIdEvenWhenCaseAndPolishLettersAreFolded() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))
        val ids = library.categories.flatMap { it.entries }.map { foldForSearch(it.title) }
        assertEquals(ids.size, ids.toSet().size, "two entries fold to the same id: ${ids.groupBy { it }.filter { it.value.size > 1 }.keys}")
    }

    @Test
    fun everyStatusSaysHowSureTheEntryIsAndNoEntryQuotesALongPassage() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))
        val known = Regex("potwierdzon|niezweryfikowan|historia, którą opowiada społeczność|ustalon", RegexOption.IGNORE_CASE)
        val longQuote = Regex("„[^”]{160,}”")
        library.categories.flatMap { it.entries }.forEach { entry ->
            val status = entry.blocks.filterIsInstance<LoreBlock.Source>().single().text.substringAfter("Status:")
            assertTrue(known.containsMatchIn(status), "the status of ${entry.title} does not say how sure it is: $status")
            assertFalse(longQuote.containsMatchIn(textOf(entry)), "a long quotation in ${entry.title}")
        }
    }

    @Test
    fun everyCategoryHasItsMinimumNumberOfEntries() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))
        val sizes = library.categories.associate { it.name to it.entries.size }
        val minimums = mapOf(
            "Pochodzenie" to 7, "Historia polskiego internetu" to 30, "Wykop: historia i zasady" to 25, "Postacie" to 8,
            "Pasty i memy" to 40, "Uniwersa" to 8, "Słownik" to 60, "Rangi i oznaczenia" to 20, "Tagi i oznaczenia treści" to 12,
            "Społeczności Hejto" to 20, "Wydarzenia i akcje" to 10, "Obyczaje i kultura" to 18, "Funkcje serwisu" to 25,
            "Hejtownik i jego tajemnice" to 6,
        )
        assertEquals(minimums.keys, sizes.keys, "a category was added or removed: update the minimums")
        minimums.forEach { (name, minimum) -> assertTrue(sizes.getValue(name) >= minimum, "$name has ${sizes[name]} entries, expected at least $minimum") }
        assertTrue(sizes.values.sum() >= 250)
    }

    @Test
    fun theShortEntriesAreOneToThreeSentences() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))

        val longForm = setOf("Pochodzenie", "Postacie", "Pasty i memy", "Uniwersa", "Słownik", "Rangi i oznaczenia")
        for (category in library.categories.filter { it.name !in longForm }) {
            category.entries.forEach { entry ->
                val body = entry.blocks.filterIsInstance<LoreBlock.Body>().joinToString(" ") { it.markdown }
                val sentences = body.split(Regex("""(?<=[.!?…])\s+""")).count { it.isNotBlank() }
                assertTrue(sentences in 1..3, "${entry.title} (${category.name}) has $sentences sentences")
            }
        }
    }

    @Test
    fun noEntryNamesAPrivateUserAndTheTextHasNoEmailsOrPhoneNumbers() {
        val text = File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)
        assertFalse(Regex("""@\p{L}""").containsMatchIn(text), "a @username pattern appears in the guide")
        assertFalse(Regex("""[\w.]+@[\w.]+\.[a-z]{2,}""").containsMatchIn(text), "an e-mail address appears in the guide")
        assertFalse(Regex("""(?<!\d)\d{3}[ -]\d{3}[ -]\d{3}(?!\d)""").containsMatchIn(text), "a phone number appears in the guide")
    }

    @Test
    fun theBigLibraryStaysFastToParseAndToSearch() {
        val text = File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)
        val start = System.nanoTime()
        val library = buildLoreLibrary(parseLoreGuide(text))

        library.search("wykop")
        repeat(50) { listOf("walesa", "pioruny", "nk", "kerfus", "ranga", "ban", "jak zalozyc", "nieistniejace slowo").forEach(library::search) }
        val millis = (System.nanoTime() - start) / 1_000_000
        assertTrue(text.length < 400_000, "the asset is ${text.length} characters: keep it small enough to load on the main path")
        assertTrue(millis < 5_000, "parsing and 400 searches took $millis ms")
    }

    @Test
    fun theNameOfHejtoIsToldAsTheCommunitysStoryAndTheFootballerEntryStatesWhatThePressReported() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))
        val all = library.categories.flatMap { it.entries }

        val name = all.single { it.title.startsWith("Skąd nazwa") }
        val nameText = textOf(name)
        assertTrue("Hajt" in nameText, "the name entry names the footballer")
        assertTrue("historia, którą opowiada społeczność" in nameText.lowercase(), "the origin is told as the community's story")
        assertFalse("legenda głosi" in nameText.lowercase(), "the old hedge is gone")

        val footballer = all.single { it.title.startsWith("Tomasz Hajto") }
        val text = textOf(footballer)
        assertTrue("w zawieszeniu" in text && "prawomocny" in text, "the verdict is stated as the press reported it")
    }

    @Test
    fun theLibraryHasLechWalesasAmaAndItIsFoundBySearchWithoutPolishLetters() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))
        val titles = library.search("AMA walesy").flatMap { c -> c.entries.map { it.title } }
        assertTrue("AMA Lecha Wałęsy" in titles, "found: $titles")
    }

    @Test
    fun theRealGuideHasNoPlainHashtagsOrMentionsBecauseTheRendererWouldTurnThemIntoLinks() {
        val library = buildLoreLibrary(parseLoreGuide(File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)))
        val markdown = Regex("""(^|[\s(])[#@]\p{L}""")
        val texts = library.intro.mapNotNull { (it as? LoreBlock.Body)?.markdown } +
            listOfNotNull(library.introNote) + library.categories.flatMap { c ->
                c.entries.flatMap { e -> e.blocks.mapNotNull { (it as? LoreBlock.Body)?.markdown ?: (it as? LoreBlock.Callout)?.markdown } + listOfNotNull(e.note) }
            }
        assertTrue(texts.isNotEmpty())
        texts.forEach { assertFalse(markdown.containsMatchIn(it), "a #tag or @user in the text would be drawn as a link: $it") }
        assertTrue(markdown.containsMatchIn(" #hajto") && markdown.containsMatchIn("(@ktos"), "the pattern itself works")
    }

    @Test
    fun theRealGuideHasNoLinksSoNothingInItCanLeaveTheApp() {
        val text = File(requiredProperty("lore.doc")).readText(Charsets.UTF_8)
        assertFalse(Regex("""\]\(|https?://|<a """).containsMatchIn(text), "the guide must stay link-free")
    }

    private fun textOf(entry: LoreEntry): String =
        entry.blocks.joinToString("\n") { block ->
            when (block) {
                is LoreBlock.Body -> block.markdown
                is LoreBlock.Callout -> block.markdown
                is LoreBlock.Source -> block.text
                else -> ""
            }
        }

    private fun requiredProperty(name: String): String =
        checkNotNull(System.getProperty(name)) { "Gradle passes -D$name to the unit tests (android/app/build.gradle.kts)" }
}
