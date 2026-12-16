package com.campusledger.app.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.campusledger.app.BuildConfig
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/** GitHub Release 中的最新版本及 APK 资产元信息 */
data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseTitle: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val publishedAt: String
)

/** 检查更新的结果密封模型 */
sealed interface UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult
    data class UpToDate(val currentVersion: String, val latestTag: String?) : UpdateCheckResult
    data object NoReleasePublished : UpdateCheckResult
}

/**
 * GitHub Releases 应用内自动检查更新与 APK 安装器：
 * - 读取 `huntuo146/QingZhangShool` 最新 Release 中的 `.apk` 附件
 * - 支持语义版本号比对、流式带进度下载与完整性校验
 * - 统一处理旧版 Android 存储写入权限与 Android 8+「安装未知应用」权限引导
 */
object AppUpdateManager {

    const val GITHUB_REPO_URL = "https://github.com/huntuo146/QingZhangShool"
    const val GITHUB_RELEASES_PAGE_URL = "$GITHUB_REPO_URL/releases"
    private const val GITHUB_LATEST_RELEASE_API =
        "https://api.github.com/repos/huntuo146/QingZhangShool/releases/latest"
    private const val GITHUB_RELEASES_LIST_API =
        "https://api.github.com/repos/huntuo146/QingZhangShool/releases?per_page=5"

    private val apiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** 规范化版本号（去除前缀 v/V 及空白） */
    fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    /**
     * 比较两个语义化版本号：
     * - 返回 > 0 表示 remote 较新
     * - 返回 == 0 表示版本一致
     * - 返回 < 0 表示 current 更新
     */
    fun compareVersion(remoteRaw: String, currentRaw: String): Int {
        val remoteCore = normalizeVersion(remoteRaw).substringBefore('-').substringBefore('+')
        val currentCore = normalizeVersion(currentRaw).substringBefore('-').substringBefore('+')
        val remoteParts = remoteCore.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val currentParts = currentCore.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(remoteParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val r = remoteParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (r != c) return r.compareTo(c)
        }
        return 0
    }

    /** 将字节大小格式化为易读 MB/KB 文案 */
    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "未知大小"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.2f MB", mb)
        } else {
            val kb = bytes / 1024.0
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    /** 解析单个 GitHub Release JSON 对象，提取最新 `.apk` 附件（纯函数，便于单测） */
    internal fun parseReleaseObject(obj: JsonObject): AppReleaseInfo? {
        if (obj.optBoolean("draft")) return null
        val tagName = obj.optString("tag_name")
        if (tagName.isBlank()) return null

        val assets = obj.get("assets")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        var chosenAsset: JsonObject? = null
        for (item in assets) {
            if (!item.isJsonObject) continue
            val asset = item.asJsonObject
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("http")) {
                // 若存在多个 APK，优先选名称带 release 的正式包
                if (chosenAsset == null || name.contains("release", ignoreCase = true)) {
                    chosenAsset = asset
                }
            }
        }
        val apk = chosenAsset ?: return null

        val versionName = normalizeVersion(tagName)
        return AppReleaseInfo(
            tagName = tagName,
            versionName = versionName,
            releaseTitle = obj.optString("name").ifBlank { tagName },
            releaseNotes = obj.optString("body").trim(),
            htmlUrl = obj.optString("html_url").ifBlank { GITHUB_RELEASES_PAGE_URL },
            apkName = apk.optString("name"),
            apkDownloadUrl = apk.optString("browser_download_url"),
            apkSizeBytes = apk.optLong("size"),
            publishedAt = obj.optString("published_at")
        )
    }

    /** 从 GitHub Releases 接口检测是否存在更新版本 */
    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val latest = fetchSingleRelease(GITHUB_LATEST_RELEASE_API)
                ?: fetchFirstReleaseFromList(GITHUB_RELEASES_LIST_API)
                ?: return@runCatching UpdateCheckResult.NoReleasePublished

            if (compareVersion(latest.versionName, currentVersion) > 0) {
                UpdateCheckResult.UpdateAvailable(latest)
            } else {
                UpdateCheckResult.UpToDate(
                    currentVersion = normalizeVersion(currentVersion),
                    latestTag = latest.tagName
                )
            }
        }
    }

    private fun fetchSingleRelease(url: String): AppReleaseInfo? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        apiClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) return null
            if (resp.code == 403 || resp.code == 429) {
                throw IOException("GitHub 接口访问受限，请稍后重试或点击「仓库地址」前往下载")
            }
            if (!resp.isSuccessful) {
                throw IOException("检查更新失败（HTTP ${resp.code}），请稍后重试")
            }
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            val root = JsonParser.parseString(body)
            if (!root.isJsonObject) return null
            return parseReleaseObject(root.asJsonObject)
        }
    }

    private fun fetchFirstReleaseFromList(url: String): AppReleaseInfo? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        apiClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) return null
            if (resp.code == 403 || resp.code == 429) {
                throw IOException("GitHub 接口访问受限，请稍后重试或点击「仓库地址」前往下载")
            }
            if (!resp.isSuccessful) {
                throw IOException("检查更新失败（HTTP ${resp.code}），请稍后重试")
            }
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return null
            val root = JsonParser.parseString(body)
            if (!root.isJsonArray) return null
            for (el in root.asJsonArray) {
                if (el.isJsonObject) {
                    val parsed = parseReleaseObject(el.asJsonObject)
                    if (parsed != null) return parsed
                }
            }
            return null
        }
    }

    /** 下载最新 Release APK 到应用专属下载目录，并实时回调字节进度 */
    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.cacheDir
            val updatesDir = File(baseDir, "updates").apply { mkdirs() }
            // 清理历史残留安装包，节省机身空间
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile && (old.name.endsWith(".apk") || old.name.endsWith(".part"))) {
                    old.delete()
                }
            }

            val safeName = release.apkName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "campus-ledger-${release.versionName}.apk" }
            val partFile = File(updatesDir, "$safeName.part")
            val finalFile = File(updatesDir, safeName)

            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            downloadClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("下载安装包失败（HTTP ${resp.code}），可改用浏览器打开下载")
                }
                val body = resp.body ?: throw IOException("安装包响应为空，请重试")
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes
                var downloaded = 0L
                var lastEmitTime = 0L

                onProgress(0L, totalBytes)
                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastEmitTime >= 100L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmitTime = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L || (totalBytes > 0L && downloaded < totalBytes)) {
                    partFile.delete()
                    throw IOException("安装包下载不完整，请重试")
                }
            }

            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            finalFile
        }
    }

    /** Android 8~9 需申请旧版外部存储写入权限；Android 10+ 应用专属目录免申请 */
    fun needsLegacyStoragePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.P) return false
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) != PackageManager.PERMISSION_GRANTED
    }

    /** Android 8+ 是否已授权「安装未知应用」权限 */
    fun canRequestPackageInstalls(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    /** 构造跳转系统「安装未知应用」授权页的 Intent */
    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    /** 通过 FileProvider 构造安全拉起系统 APK 安装器的 Intent */
    fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    /** 在系统浏览器打开指定链接（仓库首页 / Release 下载页） */
    fun openExternalUrl(context: Context, url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}

private fun JsonObject.optString(key: String): String {
    val el: JsonElement = get(key) ?: return ""
    return if (el.isJsonPrimitive) el.asString else ""
}

private fun JsonObject.optLong(key: String): Long {
    val el: JsonElement = get(key) ?: return 0L
    return if (el.isJsonPrimitive) runCatching { el.asLong }.getOrDefault(0L) else 0L
}

private fun JsonObject.optBoolean(key: String): Boolean {
    val el: JsonElement = get(key) ?: return false
    return if (el.isJsonPrimitive) runCatching { el.asBoolean }.getOrDefault(false) else false
}
