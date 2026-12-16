package com.campusledger.app.core

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateManagerTest {

    @Test
    fun compareVersionHandlesSemverAndVPrefix() {
        assertTrue(AppUpdateManager.compareVersion("v3.2.0", "3.1.5") > 0)
        assertTrue(AppUpdateManager.compareVersion("3.1.10", "3.1.9") > 0)
        assertTrue(AppUpdateManager.compareVersion("v4.0", "3.9.9") > 0)
        assertEquals(0, AppUpdateManager.compareVersion("v3.1.5", "3.1.5"))
        assertTrue(AppUpdateManager.compareVersion("3.1.4", "3.1.5") < 0)
    }

    @Test
    fun parseReleaseObjectPrefersReleaseApkAndSkipsDraft() {
        val json = """
            {
              "tag_name": "v3.2.0",
              "name": "轻账校园 v3.2.0",
              "draft": false,
              "body": "- 新增应用内检查更新",
              "html_url": "https://github.com/huntuo146/QingZhangShool/releases/tag/v3.2.0",
              "published_at": "2026-12-16T05:00:00Z",
              "assets": [
                {
                  "name": "campus-ledger-v3.2.0-debug.apk",
                  "size": 123456,
                  "browser_download_url": "https://github.com/huntuo146/QingZhangShool/releases/download/v3.2.0/campus-ledger-v3.2.0-debug.apk"
                },
                {
                  "name": "campus-ledger-v3.2.0-release.apk",
                  "size": 2516582,
                  "browser_download_url": "https://github.com/huntuo146/QingZhangShool/releases/download/v3.2.0/campus-ledger-v3.2.0-release.apk"
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateManager.parseReleaseObject(JsonParser.parseString(json).asJsonObject)
        assertNotNull(parsed)
        assertEquals("v3.2.0", parsed!!.tagName)
        assertEquals("3.2.0", parsed.versionName)
        assertEquals("campus-ledger-v3.2.0-release.apk", parsed.apkName)
        assertEquals(2516582L, parsed.apkSizeBytes)

        val draftJson = """{"tag_name": "v3.2.1", "draft": true, "assets": []}"""
        assertNull(AppUpdateManager.parseReleaseObject(JsonParser.parseString(draftJson).asJsonObject))
    }

    @Test
    fun formatFileSizeDisplaysMegabytesAndKilobytes() {
        assertEquals("2.40 MB", AppUpdateManager.formatFileSize((2.4 * 1024 * 1024).toLong()))
        assertEquals("512 KB", AppUpdateManager.formatFileSize(512L * 1024L))
        assertEquals("未知大小", AppUpdateManager.formatFileSize(0L))
    }
}
