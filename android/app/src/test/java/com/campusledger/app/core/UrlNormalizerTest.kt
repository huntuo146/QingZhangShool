package com.campusledger.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [UrlNormalizer] 纯 JVM 单元测试（零 Android SDK 依赖）。
 */
class UrlNormalizerTest {

    // ---------------- 正常路径 ----------------

    @Test
    fun trimsSurroundingWhitespace() {
        assertNormalized("http://10.0.2.2:8000/", "   http://10.0.2.2:8000   ")
        assertNormalized("https://example.com/", "\n\thttps://example.com/\t\n")
    }

    @Test
    fun appendsTrailingSlash() {
        assertNormalized("https://example.com/", "https://example.com")
        assertNormalized("https://example.com/ledger/", "https://example.com/ledger")
        assertNormalized("https://example.com/ledger/", "https://example.com/ledger/")
    }

    @Test
    fun keepsPortAndSubPath() {
        assertNormalized("https://example.com:8443/ledger/", "https://example.com:8443/ledger")
        assertNormalized("http://10.0.2.2:8000/api/", "http://10.0.2.2:8000/api/")
        assertNormalized("http://localhost:8000/", "http://localhost:8000")
    }

    @Test
    fun dropsQueryAndFragment() {
        assertNormalized("https://example.com/ledger/", "https://example.com/ledger?token=abc")
        assertNormalized("https://example.com/ledger/", "https://example.com/ledger#section")
        assertNormalized("https://example.com/", "https://example.com/?a=1&b=2#frag")
    }

    @Test
    fun normalizesSchemeAndHostCase() {
        assertNormalized("https://example.com/", "HTTPS://EXAMPLE.COM")
        assertNormalized("http://example.com/Path/", "http://Example.COM/Path")
    }

    @Test
    fun collapsesRepeatedSlashes() {
        assertNormalized("https://example.com/ledger/", "https://example.com//ledger//")
        assertNormalized("https://example.com/", "https://example.com///")
    }

    @Test
    fun acceptsIpv4AndLocalhost() {
        assertNormalized("http://127.0.0.1:8000/", "http://127.0.0.1:8000")
        assertNormalized("http://192.168.1.20:8000/", "http://192.168.1.20:8000/")
    }

    // ---------------- 拒绝路径 ----------------

    @Test
    fun rejectsEmptyOrBlank() {
        assertRejected("")
        assertRejected("   ")
        assertRejected("\n\t ")
    }

    @Test
    fun rejectsNonHttpScheme() {
        assertRejected("ftp://example.com/")
        assertRejected("ws://example.com/")
        assertRejected("file:///etc/passwd")
    }

    @Test
    fun rejectsMissingHost() {
        assertRejected("http://")
        assertRejected("http:///path")
        assertRejected("example.com")
        assertRejected("//example.com")
    }

    @Test
    fun rejectsUserInfoCredentials() {
        assertRejected("http://user:pass@example.com/")
        assertRejected("http://user@example.com/")
        assertRejected("https://admin:123456@example.com/ledger/")
    }

    @Test
    fun rejectsIllegalPort() {
        assertRejected("http://example.com:0/")
        assertRejected("http://example.com:65536/")
        assertRejected("http://example.com:abc/")
        assertRejected("http://example.com:-1/")
    }

    @Test
    fun rejectsWhitespaceAndNonAscii() {
        assertRejected("http://exa mple.com/")
        assertRejected("http://example.com/led ger/")
        assertRejected("http://例子.com/")
        assertRejected("http://示例.中国/账本/")
    }

    // ---------------- 辅助断言 ----------------

    private fun assertNormalized(expected: String, input: String) {
        val result = UrlNormalizer.normalizeBaseUrl(input)
        assertTrue(
            "期望规范化成功: <$input> -> <$expected>，实际失败: ${result.exceptionOrNull()?.message}",
            result.isSuccess
        )
        assertEquals("规范化结果不符: <$input>", expected, result.getOrNull())
    }

    private fun assertRejected(input: String) {
        val result = UrlNormalizer.normalizeBaseUrl(input)
        assertTrue(
            "期望被拒绝: <$input>，实际得到: ${result.getOrNull()}",
            result.isFailure
        )
    }
}
