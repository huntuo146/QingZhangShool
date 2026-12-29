package com.campusledger.app.core

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class AppUpdateManagerTest {

    @Test
    fun compareVersionHandlesSemverAndVPrefix() {
        assertTrue(AppUpdateManager.compareVersion("v1.3", "1.2") > 0)
        assertTrue(AppUpdateManager.compareVersion("1.2.1", "1.2") > 0)
        assertTrue(AppUpdateManager.compareVersion("v2.0", "1.9.9") > 0)
        assertEquals(0, AppUpdateManager.compareVersion("v1.2", "1.2"))
        assertTrue(AppUpdateManager.compareVersion("1.1", "1.2") < 0)
    }

    @Test
    fun parseReleaseObjectPrefersReleaseApkAndSkipsDraft() {
        val json = """
            {
              "tag_name": "v1.2",
              "name": "轻账校园 v1.2",
              "draft": false,
              "body": "- 新增国内镜像检查更新",
              "html_url": "https://github.com/huntuo146/QingZhangShool/releases/tag/v1.2",
              "published_at": "2026-12-16T05:00:00Z",
              "assets": [
                {
                  "name": "campus-ledger-v1.2-debug.apk",
                  "size": 123456,
                  "browser_download_url": "https://github.com/huntuo146/QingZhangShool/releases/download/v1.2/campus-ledger-v1.2-debug.apk"
                },
                {
                  "name": "campus-ledger-v1.2-release.apk",
                  "size": 2516582,
                  "browser_download_url": "https://github.com/huntuo146/QingZhangShool/releases/download/v1.2/campus-ledger-v1.2-release.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateManager.parseReleaseObject(JsonParser.parseString(json).asJsonObject)
        assertNotNull(parsed)
        assertEquals("v1.2", parsed!!.tagName)
        assertEquals("1.2", parsed.versionName)
        assertEquals("campus-ledger-v1.2-release.apk", parsed.apkName)
        assertEquals(2516582L, parsed.apkSizeBytes)

        val draftJson = """{"tag_name": "v1.3", "draft": true, "assets": []}"""
        assertNull(AppUpdateManager.parseReleaseObject(JsonParser.parseString(draftJson).asJsonObject))
    }

    @Test
    fun parseReleasesAtomXmlExtractsLatestTagAndApkUrl() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <entry>
                <updated>2026-12-16T08:00:00Z</updated>
                <link rel="alternate" type="text/html" href="https://github.com/huntuo146/QingZhangShool/releases/tag/v1.2"/>
                <title>轻账校园 v1.2</title>
                <content type="html">&lt;ul&gt;&lt;li&gt;新增国内镜像更新&lt;/li&gt;&lt;/ul&gt;</content>
              </entry>
            </feed>
        """.trimIndent()
        val parsed = AppUpdateManager.parseReleasesAtomXml(xml)
        assertNotNull(parsed)
        assertEquals("v1.2", parsed!!.tagName)
        assertEquals("1.2", parsed.versionName)
        assertEquals(
            "https://github.com/huntuo146/QingZhangShool/releases/download/v1.2/campus-ledger-v1.2-release.apk",
            parsed.apkDownloadUrl
        )
        assertTrue(parsed.releaseNotes.contains("新增国内镜像更新"))
    }

    @Test
    fun chinaNetworkAndMirrorUrlHelpersWork() {
        assertTrue(AppUpdateManager.isChinaNetworkEnvironment("Asia/Shanghai", "US", "en"))
        assertTrue(AppUpdateManager.isChinaNetworkEnvironment("UTC", "CN", "en"))
        assertFalse(AppUpdateManager.isChinaNetworkEnvironment("America/New_York", "US", "en"))
        assertEquals(
            "https://gh-proxy.com/https://github.com/huntuo146/QingZhangShool/releases.atom",
            AppUpdateManager.buildMirrorUrl(
                "https://github.com/huntuo146/QingZhangShool/releases.atom",
                "https://gh-proxy.com/"
            )
        )
    }

    @Test
    fun formatFileSizeDisplaysMegabytesAndKilobytes() {
        assertEquals("2.40 MB", AppUpdateManager.formatFileSize((2.4 * 1024 * 1024).toLong()))
        assertEquals("512 KB", AppUpdateManager.formatFileSize(512L * 1024L))
        assertEquals("未知大小", AppUpdateManager.formatFileSize(0L))
    }

    @Test
    fun uniquePartFileIsolationPreventsStaleAttemptFromDeletingActiveDownload() {
        val tempDir = Files.createTempDirectory("campus-ledger-upd-test").toFile()
        try {
            val stalePart = AppUpdateManager.createAttemptPartFile(tempDir, "campus-ledger-v1.4.1-release.apk")
            val activePart = AppUpdateManager.createAttemptPartFile(tempDir, "campus-ledger-v1.4.1-release.apk")
            assertNotEquals(stalePart.name, activePart.name)

            stalePart.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x00))
            activePart.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x08))

            // 模拟旧直连超时后清理自己的临时文件，不得影响新镜像下载的 .part
            stalePart.delete()
            assertTrue(activePart.exists())

            val finalApk = File(tempDir, "campus-ledger-v1.4.1-release.apk")
            val committed = AppUpdateManager.commitDownloadedPartFile(activePart, finalApk)
            assertTrue(committed.exists())
            assertEquals(7L, committed.length())
            assertFalse(activePart.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun commitDownloadedPartFileRejectsNonApkHtmlResponse() {
        val tempDir = Files.createTempDirectory("campus-ledger-upd-html").toFile()
        try {
            val badPart = AppUpdateManager.createAttemptPartFile(tempDir, "campus-ledger-v1.4.1-release.apk")
            badPart.writeText("<html><body>502 Bad Gateway</body></html>")
            val finalApk = File(tempDir, "campus-ledger-v1.4.1-release.apk")

            var threw = false
            try {
                AppUpdateManager.commitDownloadedPartFile(badPart, finalApk)
            } catch (_: IOException) {
                threw = true
            }
            assertTrue(threw)
            assertFalse(badPart.exists())
            assertFalse(finalApk.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
