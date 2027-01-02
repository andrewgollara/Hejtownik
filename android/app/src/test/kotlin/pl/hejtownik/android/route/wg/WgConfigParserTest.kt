package pl.hejtownik.android.route.wg

import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WgConfigParserTest {

    private fun key(seed: Int): String = Base64.getEncoder().encodeToString(ByteArray(32) { (it + seed).toByte() })

    private val privateKey = key(1)
    private val publicKey = key(50)
    private val presharedKey = key(100)

    private fun config(
        replace: Map<String, String?> = emptyMap(),
        extraInterface: List<String> = emptyList(),
        extraPeer: List<String> = emptyList(),
    ): String {
        val interfaceLines = linkedMapOf(
            "PrivateKey" to privateKey,
            "Address" to "10.8.0.2/32, fd00:8::2/128",
            "DNS" to "10.8.0.1",
        )
        val peerLines = linkedMapOf(
            "PublicKey" to publicKey,
            "Endpoint" to "vpn.example.test:51820",
            "AllowedIPs" to "0.0.0.0/0, ::/0",
        )
        fun apply(lines: LinkedHashMap<String, String>) {
            for ((name, value) in replace) {
                val existing = lines.keys.firstOrNull { it.equals(name, ignoreCase = true) } ?: continue
                if (value == null) lines.remove(existing) else lines[existing] = value
            }
        }
        apply(interfaceLines)
        apply(peerLines)
        return buildString {
            appendLine("[Interface]")
            interfaceLines.forEach { (k, v) -> appendLine("$k = $v") }
            extraInterface.forEach { appendLine(it) }
            appendLine()
            appendLine("[Peer]")
            peerLines.forEach { (k, v) -> appendLine("$k = $v") }
            extraPeer.forEach { appendLine(it) }
        }
    }

    private fun valid(text: String): WgConfig = assertIs<WgParse.Valid>(WgConfigParser.parse(text), "expected a valid configuration").config

    private fun rejected(text: String): WgReject = assertIs<WgParse.Rejected>(WgConfigParser.parse(text), "expected a rejection").reject

    private fun assertRejected(kind: WgRejectKind, text: String, line: Int? = null) {
        val reject = rejected(text)
        assertEquals(kind, reject.kind)
        if (line != null) assertEquals(line, reject.line, "line of $kind")
    }



    @Test
    fun aFullTunnelConfigurationIsAcceptedAndSummarised() {
        val summary = valid(config()).summary
        assertEquals("vpn.example.test:51820", summary.endpoint)
        assertEquals(publicKey, summary.publicKey)
        assertEquals(listOf("10.8.0.1"), summary.dns)
        assertEquals(listOf("0.0.0.0/0", "::/0"), summary.allowedIps)
    }

    @Test
    fun theSummaryNeverContainsThePrivateOrThePresharedKey() {
        val config = valid(config(extraPeer = listOf("PresharedKey = $presharedKey")))
        val shown = config.summary.toString()
        assertFalse(privateKey in shown)
        assertFalse(presharedKey in shown)
        assertFalse(privateKey in config.toString() || presharedKey in config.toString(), "toString of the configuration is redacted")
    }

    @Test
    fun anIpv6EndpointInBracketsAndAHostnameBothPass() {
        assertEquals("[2001:db8::1]:443", valid(config(replace = mapOf("Endpoint" to "[2001:db8::1]:443"))).summary.endpoint)
        assertEquals("203.0.113.9:51820", valid(config(replace = mapOf("Endpoint" to "203.0.113.9:51820"))).summary.endpoint)
        assertEquals("a-b.vpn.example.test:1", valid(config(replace = mapOf("Endpoint" to "a-b.vpn.example.test:1"))).summary.endpoint)
    }

    @Test
    fun commentsBlankLinesWindowsLineEndsAndAnyCaseOfKeysAndSectionsAreFine() {
        val text = "# my server\r\n[INTERFACE]\r\nprivatekey=$privateKey # not shown\r\n  ADDRESS =   10.8.0.2/32  \r\nDns=10.8.0.1\r\n\r\n[peer]\r\nPUBLICKEY = $publicKey\r\nendpoint = vpn.example.test:51820\r\nallowedips = 0.0.0.0/0\r\nAllowedIPs = ::/0\r\n"
        val summary = valid(text).summary
        assertEquals(listOf("0.0.0.0/0", "::/0"), summary.allowedIps, "AllowedIPs lines add up, as in wg-quick")
        assertEquals(listOf("10.8.0.1"), summary.dns)
    }

    @Test
    fun severalDnsLinesAndSearchDomainsAreKeptAndOneAddressIsEnough() {
        val config = valid(config(replace = mapOf("DNS" to "10.8.0.1, 1.1.1.1, example.test"), extraInterface = listOf("DNS = fd00:8::1")))
        assertEquals(listOf("10.8.0.1", "1.1.1.1", "fd00:8::1", "example.test"), config.summary.dns)
        assertEquals(listOf("10.8.0.1", "1.1.1.1", "fd00:8::1"), config.dnsServers, "only the addresses are servers; a name is a search domain")
    }

    @Test
    fun anApplicationListInTheFileIsIgnoredNotKept() {

        val config = valid(config(extraInterface = listOf("IncludedApplications = com.other.app", "ExcludedApplications = pl.hejtownik.app")))
        assertFalse("Applications" in config.canonicalText())
        assertFalse("com.other.app" in config.canonicalText())
    }

    @Test
    fun theCanonicalTextParsesBackToTheSameThingAndCarriesNoCommentsAndNoSurprises() {
        val original = valid(config(replace = mapOf("DNS" to "10.8.0.1, example.test"), extraInterface = listOf("MTU = 1380", "ListenPort = 51000"), extraPeer = listOf("PresharedKey = $presharedKey", "PersistentKeepalive = 25")))
        val again = valid(original.canonicalText())
        assertEquals(original.summary, again.summary)
        assertEquals(original.canonicalText(), again.canonicalText())
        assertTrue("MTU = 1380" in original.canonicalText() && "PersistentKeepalive = 25" in original.canonicalText())
        assertFalse("#" in original.canonicalText())
    }



    @Test
    fun anEmptyOrBlankOrHugeTextIsRefused() {
        assertRejected(WgRejectKind.Empty, "")
        assertRejected(WgRejectKind.Empty, "  \n\t\r\n # only a comment\n")
        assertRejected(WgRejectKind.TooLong, config() + "# ".padEnd(WgConfigParser.MAX_CHARS, 'x'))
    }

    @Test
    fun everyScriptKeyIsRefusedInAnyCaseWithItsLineNumber() {
        for (script in listOf("PreUp", "PostUp", "PreDown", "PostDown", "postup", "POSTDOWN")) {
            val text = config(extraInterface = listOf("$script = iptables -A FORWARD -i %i -j ACCEPT"))

            assertRejected(WgRejectKind.Script, text, line = 5)
        }

        assertRejected(WgRejectKind.Script, config(extraPeer = listOf("PostUp = true")))
    }

    @Test
    fun anOptionTheAppDoesNotKnowIsRefusedWithoutEchoingIt() {
        for (unknown in listOf("Table = off", "SaveConfig = true", "FwMark = 1", "Frobnicate = yes")) {
            assertRejected(WgRejectKind.UnknownOption, config(extraInterface = listOf(unknown)))
        }
        assertRejected(WgRejectKind.UnknownOption, config(extraPeer = listOf("Foo = bar")))
        assertRejected(WgRejectKind.UnknownSection, config() + "[Extra]\nA = b\n")
        assertRejected(WgRejectKind.Syntax, config(extraInterface = listOf("this line has no equals sign")), line = 5)
        assertRejected(WgRejectKind.Syntax, "PrivateKey = $privateKey\n[Interface]\n", line = 1)
    }

    @Test
    fun exactlyOneInterfaceAndExactlyOnePeer() {
        assertRejected(WgRejectKind.NoInterface, "[Peer]\nPublicKey = $publicKey\nEndpoint = vpn.example.test:51820\nAllowedIPs = 0.0.0.0/0, ::/0\n")
        assertRejected(WgRejectKind.ManyInterfaces, config() + "[Interface]\nPrivateKey = $privateKey\n")
        assertRejected(WgRejectKind.NoPeer, "[Interface]\nPrivateKey = $privateKey\nAddress = 10.8.0.2/32\nDNS = 10.8.0.1\n")
        assertRejected(WgRejectKind.ManyPeers, config() + "[Peer]\nPublicKey = ${key(70)}\nEndpoint = other.example.test:1\nAllowedIPs = 10.0.0.0/8\n")
    }

    @Test
    fun theInterfaceKeysAreChecked() {
        assertRejected(WgRejectKind.MissingPrivateKey, config(replace = mapOf("PrivateKey" to null)))
        for (bad in listOf("", "abc", privateKey.dropLast(1), privateKey.replace('A', '!'), Base64.getEncoder().encodeToString(ByteArray(31)), privateKey + privateKey)) {
            assertRejected(WgRejectKind.BadPrivateKey, config(replace = mapOf("PrivateKey" to bad)))
        }
        assertRejected(WgRejectKind.DuplicateOption, config(extraInterface = listOf("PrivateKey = $privateKey")))
        assertRejected(WgRejectKind.MissingAddress, config(replace = mapOf("Address" to null)))
        for (bad in listOf("10.8.0.2/33", "10.8.0.256/32", "fd00::2/129", "nonsense", "10.8.0.2/", "10.8.0/24")) {
            assertRejected(WgRejectKind.BadAddress, config(replace = mapOf("Address" to bad)))
        }
    }

    @Test
    fun aDnsLineIsRequiredAndMustNameAtLeastOneAddress() {
        assertRejected(WgRejectKind.MissingDns, config(replace = mapOf("DNS" to null)))
        assertRejected(WgRejectKind.MissingDns, config(replace = mapOf("DNS" to "")))
        assertRejected(WgRejectKind.MissingDns, config(replace = mapOf("DNS" to "example.test")))
        assertRejected(WgRejectKind.BadDns, config(replace = mapOf("DNS" to "10.8.0.1, 999.1.1.1")))
        assertRejected(WgRejectKind.BadDns, config(replace = mapOf("DNS" to "10.8.0.1, not_a_host!")))
    }

    @Test
    fun theMtuIsKeptInBounds() {
        for (ok in listOf("1280", "1420", "1500")) valid(config(extraInterface = listOf("MTU = $ok")))
        for (bad in listOf("0", "1279", "1501", "65535", "-1", "abc", "")) {
            assertRejected(WgRejectKind.BadMtu, config(extraInterface = listOf("MTU = $bad")))
        }
        assertRejected(WgRejectKind.DuplicateOption, config(extraInterface = listOf("MTU = 1400", "MTU = 1400")))
        assertRejected(WgRejectKind.BadListenPort, config(extraInterface = listOf("ListenPort = 65536")))
        assertRejected(WgRejectKind.BadListenPort, config(extraInterface = listOf("ListenPort = x")))
        valid(config(extraInterface = listOf("ListenPort = 0")))
    }

    @Test
    fun thePeerKeysAreChecked() {
        assertRejected(WgRejectKind.MissingPublicKey, config(replace = mapOf("PublicKey" to null)))
        assertRejected(WgRejectKind.BadPublicKey, config(replace = mapOf("PublicKey" to "short")))
        assertRejected(WgRejectKind.BadPresharedKey, config(extraPeer = listOf("PresharedKey = nope")))
        assertRejected(WgRejectKind.MissingEndpoint, config(replace = mapOf("Endpoint" to null)))
        for (bad in listOf("vpn.example.test", "vpn.example.test:0", "vpn.example.test:65536", "vpn.example.test:x", "2001:db8::1:51820", "[2001:db8::1]", "bad_host!:51820", ":51820", "[fd00::zz]:1", "-a.example.test:1")) {
            assertRejected(WgRejectKind.BadEndpoint, config(replace = mapOf("Endpoint" to bad)))
        }
        assertRejected(WgRejectKind.BadKeepalive, config(extraPeer = listOf("PersistentKeepalive = 70000")))
        assertRejected(WgRejectKind.BadKeepalive, config(extraPeer = listOf("PersistentKeepalive = soon")))
        valid(config(extraPeer = listOf("PersistentKeepalive = off")))
        valid(config(extraPeer = listOf("PersistentKeepalive = 25")))
    }

    @Test
    fun theTunnelMustTakeBothFamiliesBecauseAMissingOneLetsThatFamilyOutDirectly() {
        assertRejected(WgRejectKind.MissingAllowedIps, config(replace = mapOf("AllowedIPs" to null)))
        assertRejected(WgRejectKind.NotFullTunnelV6, config(replace = mapOf("AllowedIPs" to "0.0.0.0/0")))
        assertRejected(WgRejectKind.NotFullTunnelV4, config(replace = mapOf("AllowedIPs" to "::/0")))
        assertRejected(WgRejectKind.NotFullTunnelV4, config(replace = mapOf("AllowedIPs" to "10.0.0.0/8, fd00::/8")))
        assertRejected(WgRejectKind.NotFullTunnelV4, config(replace = mapOf("AllowedIPs" to "0.0.0.0/1, 128.0.0.0/1")))
        assertRejected(WgRejectKind.BadAllowedIps, config(replace = mapOf("AllowedIPs" to "0.0.0.0/0, ::/0, 10.0.0.0/40")))
        assertRejected(WgRejectKind.BadAllowedIps, config(replace = mapOf("AllowedIPs" to "everything")))

        valid(config(replace = mapOf("AllowedIPs" to "0.0.0.0/0, 0:0:0:0:0:0:0:0/0")))
        assertRejected(WgRejectKind.NotFullTunnelV4, config(replace = mapOf("AllowedIPs" to "10.0.0.0/0, ::/0")))
    }



    @Test
    fun aRejectionCarriesOnlyAKindAndALineNeverAnyTextOfTheInput() {
        val marker = "SECRETMARKER1234567890abcdefghijklmnopqrstuvwxyz="
        val inputs = listOf(
            config(replace = mapOf("PrivateKey" to marker)),
            config(extraInterface = listOf("$marker = x")),
            config(extraInterface = listOf("PostUp = $marker")),
            config(replace = mapOf("Endpoint" to "$marker:51820")),
            config(replace = mapOf("DNS" to marker)),
            "$marker\n",
            "[$marker]\n",
        )
        for (input in inputs) {
            val parsed = WgConfigParser.parse(input)
            val reject = assertIs<WgParse.Rejected>(parsed, input).reject
            assertFalse("SECRETMARKER" in reject.toString(), "the rejection echoes the input: $reject")
            assertFalse("SECRETMARKER" in parsed.toString())
        }
    }

    @Test
    fun theParserNeverThrowsWhateverItIsGiven() {
        val rng = java.util.Random(7)
        val pieces = listOf("[Interface]", "[Peer]", "=", "= =", "PrivateKey", "\u0000", "😀", "AllowedIPs = ", "/", "::", "[", "]", ":", "\n", "\r", "#", " ", "9".repeat(40), "Endpoint = [::1", "DNS=,,,", "MTU=99999999999999999999")
        repeat(3000) {
            val text = buildString { repeat(rng.nextInt(1, 30)) { append(pieces[rng.nextInt(pieces.size)]); if (rng.nextBoolean()) append('\n') } }
            when (val result = WgConfigParser.parse(text)) {
                is WgParse.Valid -> Unit
                is WgParse.Rejected -> if (result.reject.kind == WgRejectKind.Syntax) assertNotNull(result.reject.line, "a syntax error always says where: ${text.length} chars")
            }
        }
    }

    @Test
    fun anyKindOfLineSeparatorIsOneLineBreakAndLineNumbersCountThem() {
        val unix = config()
        valid(unix.replace("\n", "\r\n"))
        valid(unix.replace("\n", "\r"))

        val bad = unix.replace("[Peer]", "PostUp = x\n[Peer]")
        val expected = (WgConfigParser.parse(bad) as WgParse.Rejected).reject
        assertEquals(WgRejectKind.Script, expected.kind)
        assertEquals(expected, (WgConfigParser.parse(bad.replace("\n", "\r")) as WgParse.Rejected).reject)
        assertEquals(expected, (WgConfigParser.parse(bad.replace("\n", "\r\n")) as WgParse.Rejected).reject)
    }

    @Test
    fun theSizeLimitIsInCharactersAndExactlyAtTheLimitStillParses() {
        val body = config()
        val padded = body + "#".repeat(WgConfigParser.MAX_CHARS - body.length)
        assertEquals(WgConfigParser.MAX_CHARS, padded.length)
        valid(padded)
        assertNull((WgConfigParser.parse(padded + "#") as? WgParse.Valid))
    }



    private fun pokeServerOf(address: String, dns: String): String? = (WgConfigParser.parse(config(replace = mapOf("Address" to address, "DNS" to dns))) as WgParse.Valid).config.pokeServer()

    @Test
    fun theKickGoesToTheFirstDnsServerOfAFamilyTheTunnelHasAnAddressIn() {
        assertEquals("10.8.0.1", pokeServerOf("10.8.0.2/32, fd00:8::2/128", "10.8.0.1, fd00:8::1"))

        assertEquals("10.8.0.1", pokeServerOf("10.8.0.2/32", "fd00:8::1, 10.8.0.1"))
        assertEquals("fd00:8::1", pokeServerOf("fd00:8::2/128", "10.8.0.1, fd00:8::1"))

        assertEquals("fd00:8::1", pokeServerOf("10.8.0.2/32", "fd00:8::1"))
    }
}
