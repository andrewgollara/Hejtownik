package pl.hejtownik.android.ui.route

import pl.hejtownik.android.stripKotlinComments
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SecretLineMaskTest {

    @Test
    fun theValueOfAPrivateOrPresharedKeyLineIsHiddenAndNothingElseIs() {
        val text = "[Interface]\nPrivateKey = AAAAsecretBBBB=\nAddress = 10.8.0.2/32\n[Peer]\npresharedkey=ZZZZsecretYYYY=  \nPublicKey = cHVibGlj\nEndpoint = vpn.example.test:51820"
        val shown = maskSecretLines(text)
        assertEquals(text.length, shown.length, "one to one: the cursor and the selection map to themselves")
        assertFalse("secret" in shown)
        assertTrue("PrivateKey = •••••••••••••••" in shown)
        assertTrue("presharedkey=•••••••••••••••  " in shown, "the name, the spacing and the trailing spaces stay")
        assertTrue("Address = 10.8.0.2/32" in shown && "PublicKey = cHVibGlj" in shown && "Endpoint = vpn.example.test:51820" in shown)
    }

    @Test
    fun windowsLineEndingsAreKeptAndAKeyWithoutAValueIsLeftAlone() {
        val shown = maskSecretLines("PrivateKey = abc\r\nPrivateKey =\r\nPublicKey = abc")
        assertEquals("PrivateKey = •••\r\nPrivateKey =\r\nPublicKey = abc", shown)
    }

    @Test
    fun theTextIsNeverShorterOrLongerWhateverIsPasted() {
        for (text in listOf("", "\n\n", "PrivateKey", "  PrivateKey   =   x y z  ", "privatekey=\u00e9\u00e9", "PrivateKey = a#b")) {
            assertEquals(text.length, maskSecretLines(text).length, text)
        }
    }

    @Test
    fun thePasteDialogIsASecureWindowWithAMaskedField() {
        val appDir = File(checkNotNull(System.getProperty("user.dir")))
        val code = stripKotlinComments(File(appDir, "src/main/kotlin/pl/hejtownik/android/ui/route/WireGuardSection.kt").readText())
        val paste = code.substring(code.indexOf("SecureWindowWhile(secure = pasting)"), code.indexOf("when (val shown = state.wgImport)"))
        assertTrue("securePolicy = SecureFlagPolicy.SecureOn" in paste, "the dialog's own window is secure")
        assertTrue("visualTransformation = SecretLineMask" in paste, "the key lines are drawn as bullets")
    }
}
