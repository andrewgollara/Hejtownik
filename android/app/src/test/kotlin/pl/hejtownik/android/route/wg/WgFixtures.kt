package pl.hejtownik.android.route.wg

import pl.hejtownik.core.auth.SecretStore
import java.util.Base64
import kotlin.test.assertIs

object WgFixtures {
    fun key(seed: Int): String = Base64.getEncoder().encodeToString(ByteArray(32) { (it + seed).toByte() })

    val privateKey: String = key(1)
    val publicKey: String = key(50)

    val text: String = """
        [Interface]
        PrivateKey = $privateKey
        Address = 10.8.0.2/32, fd00:8::2/128
        DNS = 10.8.0.1

        [Peer]
        PublicKey = $publicKey
        Endpoint = vpn.example.test:51820
        AllowedIPs = 0.0.0.0/0, ::/0
    """.trimIndent()

    fun config(): WgConfig = assertIs<WgParse.Valid>(WgConfigParser.parse(text)).config
}

class MapSecretStore : SecretStore {
    val values = linkedMapOf<String, String>()

    override suspend fun read(key: String): String? = values[key]

    override suspend fun write(key: String, value: String) {
        values[key] = value
    }

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}
