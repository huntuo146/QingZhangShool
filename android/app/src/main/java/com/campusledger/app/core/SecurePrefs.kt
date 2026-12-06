package com.campusledger.app.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.campusledger.app.BuildConfig

/**
 * 轻账校园本地偏好抽象。
 *
 * 抽成接口的目的：纯 JVM 单元测试可以注入内存实现，无需 Robolectric。
 */
interface AppPreferences {

    /** 登录 Token（Bearer），未登录为 null */
    var token: String?

    /** 当前登录用户名，未登录为 null */
    var username: String?

    /** 后端根地址，永远以 "/" 结尾；未配置时回退 BuildConfig.DEFAULT_API_BASE_URL */
    var serverBaseUrl: String

    /** AI 服务商预设，默认 "deepseek" */
    var aiProviderPreset: String

    /** AI 接口地址，默认 "https://api.deepseek.com/v1" */
    var aiBaseUrl: String

    /** AI 密钥，默认空串（绝不落日志） */
    var aiApiKey: String

    /** AI 模型名，默认 "deepseek-chat" */
    var aiModelName: String

    /** AI 人设，默认 "rational" */
    var aiPersona: String

    /** AI 账目脱敏开关，默认 true */
    var aiDesensitized: Boolean

    /** 清空会话（token + username），保留服务器地址与 AI 配置 */
    fun clearSession()

    /** 清除自定义覆盖，恢复安装包内置默认服务器地址并返回规范化后的地址 */
    fun resetServerBaseUrlToDefault(): String = serverBaseUrl
}

/**
 * 基于 [EncryptedSharedPreferences] 的实现。
 *
 * 若个别设备 / 模拟器 Keystore 不可用（初始化抛 `GeneralSecurityException` 等），
 * 安全回退到私有 `MODE_PRIVATE` SharedPreferences，优先保证不闪退。
 */
class SecurePrefs(
    context: Context,
    private val defaultBaseUrl: String = BuildConfig.DEFAULT_API_BASE_URL
) : AppPreferences {

    private val appContext: Context = context.applicationContext ?: context

    private val prefs: SharedPreferences by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        createPreferences()
    }

    private fun createPreferences(): SharedPreferences =
        try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()

            EncryptedSharedPreferences.create(
                appContext,
                ENCRYPTED_PREFS_FILE,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // Keystore 不可用 / 旧数据损坏：回退到普通私有存储
            appContext.getSharedPreferences(FALLBACK_PREFS_FILE, Context.MODE_PRIVATE)
        }

    // ---------------- 会话 ----------------

    override var token: String?
        get() = readString(KEY_TOKEN)
        set(value) = writeString(KEY_TOKEN, value)

    override var username: String?
        get() = readString(KEY_USERNAME)
        set(value) = writeString(KEY_USERNAME, value)

    // ---------------- 服务器地址 ----------------

    override var serverBaseUrl: String
        get() {
            val normalizedDefault = UrlNormalizer.normalizeBaseUrl(defaultBaseUrl)
                .getOrElse { HARDCODED_FALLBACK_BASE_URL }
            val stored = readString(KEY_SERVER_BASE_URL).orEmpty()
            // 旧开发包曾存过 10.0.2.2，覆盖安装已预置正式地址的新包时自动切到正式地址
            val shouldUseDefault = stored.isBlank() ||
                (stored == HARDCODED_FALLBACK_BASE_URL && normalizedDefault != HARDCODED_FALLBACK_BASE_URL)
            val candidate = if (shouldUseDefault) normalizedDefault else stored

            return UrlNormalizer.normalizeBaseUrl(candidate).getOrElse { normalizedDefault }
        }
        set(value) {
            // 只持久化合法地址，非法输入直接忽略（UI 侧应先用 UrlNormalizer 校验并提示）
            val normalized = UrlNormalizer.normalizeBaseUrl(value).getOrNull() ?: return
            writeString(KEY_SERVER_BASE_URL, normalized)
        }

    override fun resetServerBaseUrlToDefault(): String {
        writeString(KEY_SERVER_BASE_URL, null)
        return UrlNormalizer.normalizeBaseUrl(defaultBaseUrl)
            .getOrElse { HARDCODED_FALLBACK_BASE_URL }
    }

    // ---------------- AI 配置 ----------------

    override var aiProviderPreset: String
        get() = readString(KEY_AI_PROVIDER_PRESET)?.takeIf { it.isNotBlank() } ?: DEFAULT_AI_PROVIDER_PRESET
        set(value) = writeString(KEY_AI_PROVIDER_PRESET, value)

    override var aiBaseUrl: String
        get() = readString(KEY_AI_BASE_URL)?.takeIf { it.isNotBlank() } ?: DEFAULT_AI_BASE_URL
        set(value) = writeString(KEY_AI_BASE_URL, value)

    override var aiApiKey: String
        get() = readString(KEY_AI_API_KEY).orEmpty()
        set(value) = writeString(KEY_AI_API_KEY, value)

    override var aiModelName: String
        get() = readString(KEY_AI_MODEL_NAME)?.takeIf { it.isNotBlank() } ?: DEFAULT_AI_MODEL_NAME
        set(value) = writeString(KEY_AI_MODEL_NAME, value)

    override var aiPersona: String
        get() = readString(KEY_AI_PERSONA)?.takeIf { it.isNotBlank() } ?: DEFAULT_AI_PERSONA
        set(value) = writeString(KEY_AI_PERSONA, value)

    override var aiDesensitized: Boolean
        get() = readBoolean(KEY_AI_DESENSITIZED, DEFAULT_AI_DESENSITIZED)
        set(value) = writeBoolean(KEY_AI_DESENSITIZED, value)

    // ---------------- 会话清理 ----------------

    override fun clearSession() {
        runCatching {
            prefs.edit()
                .remove(KEY_TOKEN)
                .remove(KEY_USERNAME)
                .apply()
        }
    }

    // ---------------- 内部读写（对 Keystore 解密异常做兜底） ----------------

    private fun readString(key: String): String? = runCatching {
        prefs.getString(key, null)?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun writeString(key: String, value: String?) {
        runCatching {
            val editor = prefs.edit()
            if (value.isNullOrEmpty()) editor.remove(key) else editor.putString(key, value)
            editor.apply()
        }
    }

    private fun readBoolean(key: String, defaultValue: Boolean): Boolean = runCatching {
        prefs.getBoolean(key, defaultValue)
    }.getOrDefault(defaultValue)

    private fun writeBoolean(key: String, value: Boolean) {
        runCatching { prefs.edit().putBoolean(key, value).apply() }
    }

    companion object {
        const val ENCRYPTED_PREFS_FILE = "campus_ledger_secure_prefs"
        const val FALLBACK_PREFS_FILE = "campus_ledger_prefs"

        const val DEFAULT_AI_PROVIDER_PRESET = "deepseek"
        const val DEFAULT_AI_BASE_URL = "https://api.deepseek.com/v1"
        const val DEFAULT_AI_MODEL_NAME = "deepseek-chat"
        const val DEFAULT_AI_PERSONA = "rational"
        const val DEFAULT_AI_DESENSITIZED = true

        private const val HARDCODED_FALLBACK_BASE_URL = "http://10.0.2.2:8000/"

        private const val KEY_TOKEN = "auth_token"
        private const val KEY_USERNAME = "auth_username"
        private const val KEY_SERVER_BASE_URL = "server_base_url"
        private const val KEY_AI_PROVIDER_PRESET = "ai_provider_preset"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_MODEL_NAME = "ai_model_name"
        private const val KEY_AI_PERSONA = "ai_persona"
        private const val KEY_AI_DESENSITIZED = "ai_desensitized"
    }
}
