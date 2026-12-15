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
}
