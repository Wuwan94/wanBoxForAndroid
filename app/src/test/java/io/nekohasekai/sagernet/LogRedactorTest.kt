package io.nekohasekai.sagernet

import io.nekohasekai.sagernet.ktx.LogRedactor
import org.junit.Assert.*
import org.junit.Test

class LogRedactorTest {
    @Test fun removesUrlPathsUserinfoTokensAndSecrets() {
        val input = "fetch https://alice:password@example.com/secret/path?token=abc#frag " +
            "Authorization: Bearer abc123 password=hidden key=abcdef"
        val output = LogRedactor.redact(input)
        for (secret in listOf("alice", "password@example", "secret/path", "token=abc", "abc123", "hidden", "abcdef")) {
            assertFalse("leaked $secret: $output", output.contains(secret))
        }
        assertTrue(output.contains("example.com"))
    }

    @Test fun redactsJsonSecretsIncludingWhitespace() {
        val output = LogRedactor.redact("""{"token":"abc def","password": "my password"}""")
        assertFalse(output.contains("abc"))
        assertFalse(output.contains("def"))
        assertFalse(output.contains("my password"))
    }

    @Test fun redactsBasicAuthAndCredentialBearingProxyLinks() {
        val output = LogRedactor.redact("Proxy-Authorization: Basic ZXhhbXBsZQ== vless://synthetic-id@example.com:443/#profile")
        assertFalse(output.contains("ZXhhbXBsZQ"))
        assertFalse(output.contains("synthetic-id"))
        assertFalse(output.contains("#profile"))
    }

    @Test fun keepsUsefulBenignContext() {
        val output = LogRedactor.redact("failed to connect: timeout 30 seconds")
        assertEquals("failed to connect: timeout 30 seconds", output)
    }

    // preview.9 复审 P2-2：WireGuard/AWG/Hysteria/AnyTLS/ShadowTLS 链接与私钥类字段同样脱敏。
    @Test fun redactsNewerProxySchemes() {
        for (scheme in listOf("wireguard", "awg", "hysteria", "anytls", "shadowtls", "WireGuard")) {
            val output = LogRedactor.redact("import $scheme://synthetic-secret@example.com:443?x=1#name done")
            assertFalse("$scheme leaked: $output", output.contains("synthetic-secret"))
            assertTrue(output.contains("[代理链接已隐藏]"))
            assertTrue(output.endsWith(" done"))
        }
    }

    @Test fun redactsKeyMaterialAndAuthFields() {
        val input = "private_key=AAAAprivA1 private-key: BBBBprivB2 PrivateKey=CCCCprivC3 " +
            "preshared_key=DDDDpskD4 preshared-key: EEEEpskE5 auth=FFFFauthF6 passphrase: GGGGpassG7 " +
            """{"private_key":"HHHH privH8","auth": "IIIIauthI9"}"""
        val output = LogRedactor.redact(input)
        for (secret in listOf("AAAAprivA1", "BBBBprivB2", "CCCCprivC3", "DDDDpskD4", "EEEEpskE5", "FFFFauthF6", "GGGGpassG7", "HHHH", "privH8", "IIIIauthI9")) {
            assertFalse("leaked $secret: $output", output.contains(secret))
        }
        assertTrue(output.contains("private_key"))
    }

    @Test fun authPrefixOfLongerWordsIsNotTreatedAsSecret() {
        assertEquals("author: alice; authority=ca", LogRedactor.redact("author: alice; authority=ca"))
    }
}
