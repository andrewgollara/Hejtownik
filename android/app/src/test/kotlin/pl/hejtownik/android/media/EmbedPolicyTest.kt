package pl.hejtownik.android.media

import pl.hejtownik.android.settings.EmbedPolicy
import pl.hejtownik.android.settings.LocalSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class EmbedPolicyTest {

    @Test
    fun theDefaultAsksFirst() = assertEquals(EmbedPolicy.Ask, LocalSettings().embedPolicy)

    @Test
    fun theStoredWordsAreFixedAndAnythingElseAsks() {
        assertEquals(listOf("ask", "always", "never"), EmbedPolicy.entries.map { it.stored }, "these words are on disk")
        for (policy in EmbedPolicy.entries) assertEquals(policy, EmbedPolicy.fromStored(policy.stored))
        for (bad in listOf(null, "", "ASK", "yes")) assertEquals(EmbedPolicy.Ask, EmbedPolicy.fromStored(bad), "stored=$bad")
    }

    @Test
    fun askShowsThePlaceholderUntilThePersonConfirms() {
        assertEquals(EmbedStep.AskFirst, embedStep(EmbedPolicy.Ask, canEmbed = true, confirmed = false))
        assertEquals(EmbedStep.Play, embedStep(EmbedPolicy.Ask, canEmbed = true, confirmed = true))
    }

    @Test
    fun alwaysPlaysAtOnceAndNeverIsOnlyTheLink() {
        for (confirmed in listOf(false, true)) {
            assertEquals(EmbedStep.Play, embedStep(EmbedPolicy.Always, canEmbed = true, confirmed = confirmed))
            assertEquals(EmbedStep.LinkOnly, embedStep(EmbedPolicy.Never, canEmbed = true, confirmed = confirmed))
        }
    }

    @Test
    fun aLinkThatIsNotAnAllowListedPlayerIsAlwaysOnlyALink() {
        for (policy in EmbedPolicy.entries) assertEquals(EmbedStep.LinkOnly, embedStep(policy, canEmbed = false, confirmed = true), policy.name)
    }

    @Test
    fun theCardPlaysInlineOnlyWhereATapCanStartAPlayer() {
        assertEquals(true, EmbedPolicy.Ask.tapStartsPlayer)
        assertEquals(true, EmbedPolicy.Always.tapStartsPlayer)
        assertEquals(false, EmbedPolicy.Never.tapStartsPlayer)
    }
}
