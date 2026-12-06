package com.campusledger.app.core

import com.campusledger.app.data.remote.ApiErrorParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.security.MessageDigest
import javax.net.ssl.SSLHandshakeException

/**
 * 验证后端地址基础混淆还原与错误文案脱敏，防止域名或 IP 泄露。
 */
class EndpointVaultTest {

    @Test
    fun `encode and decode round trip restores exact url without plaintext leak`() {
        val sampleUrl = "https://api.campus-demo.example.com/"
        val maskBytes = MessageDigest.getInstance("SHA-256")
            .digest(("campusledger-ep-v1|$sampleUrl").toByteArray(Charsets.UTF_8))
        val maskHex = maskBytes.joinToString("") { "%02x".format(it) }
        val payloadHex = EndpointVault.encode(sampleUrl, maskBytes)

        assertFalse(payloadHex.contains("https", ignoreCase = true))
        assertFalse(payloadHex.contains("example", ignoreCase = true))
        assertEquals(sampleUrl, EndpointVault.decode(payloadHex, maskHex))
    }

    @Test
    fun `decode returns empty string on invalid or blank input`() {
        assertEquals("", EndpointVault.decode("", "aabb"))
        assertEquals("", EndpointVault.decode("zz", "aabb"))
        assertEquals("", EndpointVault.decode("abc", "aabb"))
    }

    @Test
    fun `error parser hides raw hostnames and ips from ui messages`() {
        val sslMsg = ApiErrorParser.extractMessage(
            SSLHandshakeException("Hostname ledger.example.top not verified")
        )
        assertFalse(sslMsg.contains("ledger.example.top"))

        val ioMsg = ApiErrorParser.extractMessage(
            IOException("Failed to connect to 120.24.10.88:443")
        )
        assertFalse(ioMsg.contains("120.24.10.88"))

        val runtimeLeak = ApiErrorParser.extractMessage(
            IllegalStateException("Unexpected response from https://secret.example.top/api")
        )
        assertFalse(runtimeLeak.contains("secret.example.top"))
        assertTrue(runtimeLeak.isNotBlank())
    }
}
