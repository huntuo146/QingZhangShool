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
import com.campusledger.app.R
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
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
 * - 默认走 GitHub 官方 Releases 接口与直链下载
 * - 内置中国网络环境识别与国内多节点 GitHub 镜像（支持拉取最新 Release 信息与加速下载 APK）
 * - 统一处理旧版 Android 存储写入权限与 Android 8+「安装未知应用」权限引导
 */
object AppUpdateManager {

    const val GITHUB_REPO_URL = "https://github.com/huntuo146/QingZhangShool"
    const val GITHUB_RELEASES_PAGE_URL = "$GITHUB_REPO_URL/releases"
    private const val GITHUB_RELEASES_ATOM_URL = "$GITHUB_REPO_URL/releases.atom"
    private const val GITHUB_LATEST_RELEASE_API =
        "https://api.github.com/repos/huntuo146/QingZhangShool/releases/latest"
    private const val GITHUB_RELEASES_LIST_API =
        "https://api.github.com/repos/huntuo146/QingZhangShool/releases?per_page=5"

    /** 已实测可用的国内 GitHub 加速镜像池（按优先级自动故障转移） */
    val CHINA_MIRROR_PREFIXES: List<String> = listOf(
        "https://gh-proxy.com/",
        "https://hk.gh-proxy.com/",
        "https://ghproxy.cfd/"
    )

    private val CHINA_TIMEZONE_IDS: Set<String> = setOf(
        "Asia/Shanghai",
        "Asia/Chongqing",
        "Asia/Harbin",
        "Asia/Urumqi",
        "Asia/Beijing",
        "PRC",
        "Asia/Hong_Kong",
        "Asia/Macau"
    )

    private val directApiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val mirrorApiClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val directDownloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    private val mirrorDownloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** 判定当前设备是否处于中国网络环境（按系统时区与区域语言综合判断，零额外外部探测请求） */
    fun isChinaNetworkEnvironment(
        timeZoneId: String = TimeZone.getDefault().id,
        country: String = Locale.getDefault().country,
        language: String = Locale.getDefault().language
    ): Boolean {
        if (timeZoneId in CHINA_TIMEZONE_IDS) return true
        if (country.equals("CN", ignoreCase = true)) return true
        if (language.equals("zh", ignoreCase = true)) return true
        return false
    }

    /** 将 GitHub 原始链接包装为国内镜像链接 */
    fun buildMirrorUrl(rawUrl: String, mirrorPrefix: String): String {
        val cleanedPrefix = if (mirrorPrefix.endsWith("/")) mirrorPrefix else "$mirrorPrefix/"
        val cleanedUrl = rawUrl.trim()
        return if (cleanedUrl.startsWith(cleanedPrefix)) cleanedUrl else cleanedPrefix + cleanedUrl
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
        if (bytes <= 0L) return AppStrings.get(com.campusledger.app.R.string.update_unknown_size, "未知大小")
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

    /**
     * 解析 GitHub `releases.atom`（用于国内镜像通道在无法直连 `api.github.com` 时获取最新 Release 元信息）。
     */
    internal fun parseReleasesAtomXml(xml: String): AppReleaseInfo? {
        val entryMatch = Regex("<entry>([\\s\\S]*?)</entry>").find(xml) ?: return null
        val entry = entryMatch.groupValues[1]

        val linkMatch = Regex("""href=["']([^"']*/releases/tag/([^"'/?#]+))["']""").find(entry)
            ?: return null
        val htmlUrl = linkMatch.groupValues[1].trim()
        val tagName = linkMatch.groupValues[2].trim()
        if (tagName.isBlank()) return null

        val title = Regex("<title[^>]*>([\\s\\S]*?)</title>")
            .find(entry)?.groupValues?.getOrNull(1)
            ?.let(::unescapeXmlText)
            ?.trim()
            .orEmpty()
            .ifBlank { tagName }

        val updated = Regex("<updated>([\\s\\S]*?)</updated>")
            .find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty()

        val rawContent = Regex("<content[^>]*>([\\s\\S]*?)</content>")
            .find(entry)?.groupValues?.getOrNull(1).orEmpty()
        val notes = stripHtmlToPlainText(unescapeXmlText(rawContent))

        val apkName = "campus-ledger-$tagName-release.apk"
        val apkDownloadUrl = "$GITHUB_REPO_URL/releases/download/$tagName/$apkName"

        return AppReleaseInfo(
            tagName = tagName,
            versionName = normalizeVersion(tagName),
            releaseTitle = title,
            releaseNotes = notes,
            htmlUrl = htmlUrl.ifBlank { "$GITHUB_REPO_URL/releases/tag/$tagName" },
            apkName = apkName,
            apkDownloadUrl = apkDownloadUrl,
            apkSizeBytes = 0L,
            publishedAt = updated
        )
    }

    private fun unescapeXmlText(raw: String): String {
        return raw
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
    }

    private fun stripHtmlToPlainText(html: String): String {
        return html
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|li|h[1-6]|div|tr)>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<li[^>]*>", RegexOption.IGNORE_CASE), "• ")
            .replace(Regex("<[^>]+>"), "")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    /** 从 GitHub Releases 检测是否存在更新版本（支持 GitHub 直连或国内镜像通道） */
    suspend fun checkLatestRelease(
        currentVersion: String = BuildConfig.VERSION_NAME,
        useChinaMirror: Boolean = false
    ): Result<UpdateCheckResult> = withContext(Dispatchers.IO) {
        runCatching {
            val latest = if (useChinaMirror) {
                fetchLatestReleaseViaChinaMirrors()
            } else {
                fetchSingleRelease(GITHUB_LATEST_RELEASE_API)
                    ?: fetchFirstReleaseFromList(GITHUB_RELEASES_LIST_API)
            } ?: return@runCatching UpdateCheckResult.NoReleasePublished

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

    private fun fetchLatestReleaseViaChinaMirrors(): AppReleaseInfo? {
        var lastError: Throwable? = null
        for (mirror in CHINA_MIRROR_PREFIXES) {
            try {
                val atomUrl = buildMirrorUrl(GITHUB_RELEASES_ATOM_URL, mirror)
                val req = Request.Builder()
                    .url(atomUrl)
                    .header("Accept", "application/atom+xml, application/xml, text/xml")
                    .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()
                val parsed = mirrorApiClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException(
                            AppStrings.get(
                                com.campusledger.app.R.string.update_err_mirror_http_fmt,
                                "镜像节点返回 HTTP %1\$d",
                                resp.code
                            )
                        )
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use null
                    parseReleasesAtomXml(body)
                } ?: continue

                // 轻量探测一次 APK 大小，便于弹窗展示准确体积
                val detectedSize = probeApkSizeViaMirror(mirror, parsed.apkDownloadUrl)
                return if (detectedSize > 0L) {
                    parsed.copy(apkSizeBytes = detectedSize)
                } else {
                    parsed
                }
            } catch (e: Throwable) {
                lastError = e
            }
        }
        if (lastError != null) {
            throw IOException(
                AppStrings.get(
                    com.campusledger.app.R.string.update_err_mirror_failed,
                    "国内镜像拉取更新失败，请稍后重试或前往仓库手动下载"
                ),
                lastError
            )
        }
        return null
    }

    private fun probeApkSizeViaMirror(mirrorPrefix: String, rawApkUrl: String): Long {
        return runCatching {
            val headReq = Request.Builder()
                .url(buildMirrorUrl(rawApkUrl, mirrorPrefix))
                .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
                .head()
                .build()
            mirrorApiClient.newCall(headReq).execute().use { resp ->
                if (!resp.isSuccessful) 0L
                else resp.header("Content-Length")?.toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
    }

    private fun fetchSingleRelease(url: String): AppReleaseInfo? {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()
        directApiClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) return null
            if (resp.code == 403 || resp.code == 429) {
                throw IOException(
                    AppStrings.get(
                        com.campusledger.app.R.string.update_err_github_rate,
                        "GitHub 接口访问受限，请稍后重试或切换国内镜像"
                    )
                )
            }
            if (!resp.isSuccessful) {
                throw IOException(
                    AppStrings.get(
                        com.campusledger.app.R.string.update_err_check_http_fmt,
                        "检查更新失败（HTTP %1\$d），请稍后重试",
                        resp.code
                    )
                )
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
        directApiClient.newCall(req).execute().use { resp ->
            if (resp.code == 404) return null
            if (resp.code == 403 || resp.code == 429) {
                throw IOException(
                    AppStrings.get(
                        com.campusledger.app.R.string.update_err_github_rate,
                        "GitHub 接口访问受限，请稍后重试或切换国内镜像"
                    )
                )
            }
            if (!resp.isSuccessful) {
                throw IOException(
                    AppStrings.get(
                        com.campusledger.app.R.string.update_err_check_http_fmt,
                        "检查更新失败（HTTP %1\$d），请稍后重试",
                        resp.code
                    )
                )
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

    /** 生成本次下载独占的临时 `.part` 文件，避免直连超时切换镜像时旧任务误删新任务临时文件 */
    internal fun createAttemptPartFile(updatesDir: File, safeName: String): File {
        val token = UUID.randomUUID().toString().replace("-", "").take(10)
        return File(updatesDir, "$safeName.$token.part")
    }

    /** 校验文件头部是否为合法 ZIP/APK 魔数（`PK\x03\x04`），避免镜像返回 HTML 错误页伪装成安装包 */
    internal fun isValidApkArchiveHeader(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 4L) return false
        return runCatching {
            val header = ByteArray(4)
            FileInputStream(file).use { input ->
                val read = input.read(header)
                read == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    /** 将独占 `.part` 文件校验并提交为目标 `.apk`（纯 JVM 可单测） */
    internal fun commitDownloadedPartFile(partFile: File, finalFile: File): File {
        if (!partFile.exists() || !partFile.isFile || partFile.length() <= 0L) {
            throw IOException(
                AppStrings.get(
                    com.campusledger.app.R.string.update_err_part_missing,
                    "安装包临时文件缺失，请重试下载"
                )
            )
        }
        if (!isValidApkArchiveHeader(partFile)) {
            partFile.delete()
            throw IOException(
                AppStrings.get(
                    com.campusledger.app.R.string.update_err_invalid_apk,
                    "下载的安装包内容异常（非有效 APK），正在尝试其他节点或请重试"
                )
            )
        }
        finalFile.parentFile?.mkdirs()
        if (finalFile.exists()) {
            finalFile.delete()
        }
        if (!partFile.renameTo(finalFile)) {
            if (!partFile.exists()) {
                throw IOException(
                    AppStrings.get(
                        com.campusledger.app.R.string.update_err_part_cleaned,
                        "安装包临时文件已被清理，请重试下载"
                    )
                )
            }
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        return finalFile
    }

    /** 清理无关历史安装包与超期孤儿 `.part` 文件（绝不误删正在进行中的新任务临时文件） */
    internal fun pruneStaleUpdateFiles(
        updatesDir: File,
        keepFile: File,
        nowMillis: Long = System.currentTimeMillis(),
        stalePartMaxAgeMillis: Long = 15L * 60L * 1000L
    ) {
        val keepName = keepFile.name
        updatesDir.listFiles()?.forEach { file ->
            if (!file.isFile || file.name == keepName) return@forEach
            val isOldApk = file.name.endsWith(".apk", ignoreCase = true)
            val isStalePart = file.name.endsWith(".part", ignoreCase = true) &&
                (nowMillis - file.lastModified()) > stalePartMaxAgeMillis
            if (isOldApk || isStalePart) {
                runCatching { file.delete() }
            }
        }
    }

    /** 下载最新 Release APK 到应用专属下载目录，支持 GitHub 直连或国内镜像池自动容灾 */
    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        useChinaMirror: Boolean = false,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: context.cacheDir
            val updatesDir = File(baseDir, "updates").apply { mkdirs() }

            val safeName = release.apkName
                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                .ifBlank { "campus-ledger-${release.versionName}.apk" }
            val finalFile = File(updatesDir, safeName)

            val candidateUrls = if (useChinaMirror) {
                CHINA_MIRROR_PREFIXES.map { buildMirrorUrl(release.apkDownloadUrl, it) }
            } else {
                listOf(release.apkDownloadUrl)
            }
            val client = if (useChinaMirror) mirrorDownloadClient else directDownloadClient

            var lastError: Throwable? = null
            var committedFile: File? = null
            for (downloadUrl in candidateUrls) {
                coroutineContext.ensureActive()
                val attemptPartFile = createAttemptPartFile(updatesDir, safeName)
                try {
                    streamDownloadToFile(
                        client = client,
                        url = downloadUrl,
                        fallbackTotalBytes = release.apkSizeBytes,
                        partFile = attemptPartFile,
                        onProgress = onProgress
                    )
                    committedFile = commitDownloadedPartFile(attemptPartFile, finalFile)
                    break
                } catch (e: CancellationException) {
                    runCatching { attemptPartFile.delete() }
                    throw e
                } catch (e: Throwable) {
                    runCatching { attemptPartFile.delete() }
                    lastError = e
                    coroutineContext.ensureActive()
                }
            }

            val resultFile = committedFile
                ?: throw lastError ?: IOException(
                    AppStrings.get(com.campusledger.app.R.string.update_err_download_failed, "下载安装包失败，请稍后重试")
                )
            pruneStaleUpdateFiles(updatesDir, keepFile = resultFile)
            resultFile
        }
    }

    private suspend fun streamDownloadToFile(
        client: OkHttpClient,
        url: String,
        fallbackTotalBytes: Long,
        partFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", "CampusLedger-Android/${BuildConfig.VERSION_NAME}")
            .get()
            .build()

        val call = client.newCall(request)
        val cancelHook = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }
        try {
            call.execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException(
                        AppStrings.get(
                            com.campusledger.app.R.string.update_err_download_http_fmt,
                            "下载安装包失败（HTTP %1\$d）",
                            resp.code
                        )
                    )
                }
                val body = resp.body ?: throw IOException(
                    AppStrings.get(com.campusledger.app.R.string.update_err_empty_body, "安装包响应为空，请重试")
                )
                val totalBytes = body.contentLength().takeIf { it > 0L } ?: fallbackTotalBytes
                var downloaded = 0L
                var lastEmitTime = 0L

                partFile.parentFile?.mkdirs()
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
                    throw IOException(
                        AppStrings.get(com.campusledger.app.R.string.update_err_incomplete, "安装包下载不完整，请重试")
                    )
                }
            }
        } finally {
            cancelHook?.dispose()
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

    /**
     * 预检已下载 APK 与当前已安装应用的签名证书是否一致，提前发现签名冲突：
     * - 返回 `true`：签名一致，可直接无缝覆盖升级
     * - 返回 `false`：签名不一致（例如旧版使用历史测试签名），直接覆盖安装会被系统拒绝
     * - 返回 `null`：系统无法解析证书信息，交由系统安装器兜底处理
     */
    fun isApkSignatureCompatible(context: Context, apkFile: File): Boolean? {
        if (!apkFile.exists() || !apkFile.isFile) return null
        return runCatching {
            val installedDigests = readInstalledSigningDigests(context)
            val archiveDigests = readArchiveSigningDigests(context, apkFile)
            if (installedDigests.isEmpty() || archiveDigests.isEmpty()) {
                null
            } else {
                installedDigests.any { it in archiveDigests }
            }
        }.getOrNull()
    }

    private fun readInstalledSigningDigests(context: Context): Set<String> {
        val pm = context.packageManager
        val pkgName = context.packageName
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = info.signingInfo ?: return emptySet()
            val signatures = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        }
    }

    private fun readArchiveSigningDigests(context: Context, apkFile: File): Set<String> {
        val pm = context.packageManager
        val path = apkFile.absolutePath
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: return emptySet()
            val signingInfo = info.signingInfo ?: return emptySet()
            val signatures = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
                ?: return emptySet()
            @Suppress("DEPRECATION")
            info.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
        }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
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
