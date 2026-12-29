package com.campusledger.app.core

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.campusledger.app.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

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

    /** 当前登录用户绑定邮箱，未绑定为 null */
    var userEmail: String?
        get() = null
        set(_) {}

    /** 当前账号邮箱是否已完成验证 */
    var emailVerified: Boolean
        get() = false
        set(_) {}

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

    /** 外观主题：system / light / dark */
    var themeMode: String
        get() = SecurePrefs.DEFAULT_THEME_MODE
        set(_) {}

    /** 应用界面语言 tag（zh-CN / zh-HK / zh-MO / zh-TW / en / ja / es / de；空串代表未显式选择） */
    var appLanguage: String
        get() = LocaleCatalog.DEFAULT_TAG
        set(_) {}

    /** 全局默认显示货币（ISO-4217 3 位大写码，默认 CNY） */
    var defaultCurrencyCode: String
        get() = CurrencyCatalog.CNY.code
        set(_) {}

    /** 用户是否在设置页手动覆盖过货币（为 true 时切换语言不覆盖用户自定义货币） */
    var currencyManuallyOverridden: Boolean
        get() = false
        set(_) {}

    /** 是否已完成首次启动的语言/地区选择引导 */
    var languageOnboardingCompleted: Boolean
        get() = false
        set(_) {}

    /** 金额隐私遮挡模式（开启后首页与账单金额显示为 <币种>****） */
    var hideAmounts: Boolean
        get() = false
        set(_) {}

    /** 本月总预算提前预警阈值百分比（70 / 80 / 90） */
    var budgetWarningPercent: Int
        get() = SecurePrefs.DEFAULT_BUDGET_WARNING_PERCENT
        set(_) {}

    /** OCR 默认识别模式：auto / receipt / takeout */
    var defaultOcrMode: String
        get() = SecurePrefs.DEFAULT_OCR_MODE
        set(_) {}

    /** OCR 引擎：ai（视觉模型）/ local（本地 RapidOCR），默认 ai */
    var ocrEngine: String
        get() = SecurePrefs.DEFAULT_OCR_ENGINE
        set(_) {}

    /** AI 识图失败或未配置凭据时是否自动回退本地 OCR，默认 true */
    var ocrFallbackToLocal: Boolean
        get() = SecurePrefs.DEFAULT_OCR_FALLBACK_TO_LOCAL
        set(_) {}

    /** 视觉模型来源：follow_analysis（跟随 AI 消费分析）/ custom（自定义） */
    var ocrVisionSource: String
        get() = SecurePrefs.DEFAULT_OCR_VISION_SOURCE
        set(_) {}

    /** 自定义视觉服务商预设，默认 "deepseek" */
    var ocrVisionPreset: String
        get() = SecurePrefs.DEFAULT_OCR_VISION_PRESET
        set(_) {}

    /** 自定义视觉接口地址，默认 "https://api.deepseek.com/v1" */
    var ocrVisionBaseUrl: String
        get() = SecurePrefs.DEFAULT_OCR_VISION_BASE_URL
        set(_) {}

    /** 自定义视觉密钥，默认空串（绝不落日志） */
    var ocrVisionApiKey: String
        get() = ""
        set(_) {}

    /** 自定义视觉模型名，默认空串 */
    var ocrVisionModelName: String
        get() = ""
        set(_) {}

    /** 个人手写记账默认支出分类（空串表示不预设） */
    var defaultExpenseCategory: String
        get() = SecurePrefs.DEFAULT_EXPENSE_CATEGORY
        set(_) {}

    /** AI 顾问自定义分析人设提示词 */
    var aiCustomPersonaPrompt: String
        get() = ""
        set(_) {}

    /** 是否默认允许 AI 模型开启思考模式 */
    var aiEnableThinking: Boolean
        get() = SecurePrefs.DEFAULT_AI_ENABLE_THINKING
        set(_) {}

    /** AI 思考强度：low / medium / high / max（低 / 中 / 高 / 极限） */
    var aiReasoningEffort: String
        get() = SecurePrefs.DEFAULT_AI_REASONING_EFFORT
        set(_) {}

    /** AI 最大输出长度 Max Tokens（512–65536，默认 8192） */
    var aiMaxTokens: Int
        get() = SecurePrefs.DEFAULT_AI_MAX_TOKENS
        set(_) {}

    /** AI 采样温度 Temperature（0.0–2.0，默认 0.7） */
    var aiTemperature: Float
        get() = SecurePrefs.DEFAULT_AI_TEMPERATURE
        set(_) {}

    /** 是否已同意《用户服务协议》与《隐私保护政策》 */
    var userAgreementAccepted: Boolean
        get() = false
        set(_) {}

    /** 是否已执行过首次启动的安卓运行时权限请求引导 */
    var initialPermissionsRequested: Boolean
        get() = false
        set(_) {}

    /** 预算超支 / 预警本地通知开关，默认 true */
    var budgetNotifyEnabled: Boolean
        get() = SecurePrefs.DEFAULT_BUDGET_NOTIFY_ENABLED
        set(_) {}

    /** 每日定时记账提醒开关，默认 false */
    var dailyReminderEnabled: Boolean
        get() = false
        set(_) {}

    /** 每日记账提醒小时（0–23），默认 21 */
    var dailyReminderHour: Int
        get() = SecurePrefs.DEFAULT_DAILY_REMINDER_HOUR
        set(_) {}

    /** 每日记账提醒分钟（0–59），默认 30 */
    var dailyReminderMinute: Int
        get() = SecurePrefs.DEFAULT_DAILY_REMINDER_MINUTE
        set(_) {}

    /** 最近一次已弹出预算预警的去重键，格式如 `2026-12:warning` / `2026-12:exceeded` */
    var lastBudgetAlertKey: String
        get() = ""
        set(_) {}

    /** 分账同步个人账本时上次选择的“我是哪位成员” */
    var lastSplitSelfMember: String
        get() = ""
        set(_) {}

    /** Widget 快照缓存：月份标题（供 Wave 2 使用） */
    var widgetMonthLabel: String
        get() = ""
        set(_) {}

    /** Widget 快照缓存：本月支出（分） */
    var widgetExpenseCents: Long
        get() = 0L
        set(_) {}

    /** Widget 快照缓存：本月剩余（分） */
    var widgetRemainingCents: Long
        get() = 0L
        set(_) {}

    /** Widget 快照缓存：今日可用（分） */
    var widgetDailyAvailableCents: Long
        get() = 0L
        set(_) {}

    /** Widget 快照缓存：本月预算上限（分） */
    var widgetBudgetLimitCents: Long
        get() = 0L
        set(_) {}

    /** 本地偏好变更版本号：供 Compose 页面实时响应主题与隐私等设置变更 */
    val preferencesVersion: StateFlow<Long>
        get() = DEFAULT_PREFERENCES_VERSION
}

private val DEFAULT_PREFERENCES_VERSION: StateFlow<Long> = MutableStateFlow(0L)

/**
 * 基于 [EncryptedSharedPreferences] 的实现。
 *
 * 若个别设备 / 模拟器 Keystore 不可用（初始化抛 `GeneralSecurityException` 等），
 * 安全回退到私有 `MODE_PRIVATE` SharedPreferences，优先保证不闪退。
 */
class SecurePrefs(
    context: Context,
    private val defaultBaseUrl: String = EndpointVault.defaultBaseUrl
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

    private val _preferencesVersion = MutableStateFlow(0L)
    override val preferencesVersion: StateFlow<Long> = _preferencesVersion.asStateFlow()

    private fun notifyPreferencesChanged() {
        _preferencesVersion.update { it + 1L }
    }

    // ---------------- 会话 ----------------

    override var token: String?
        get() = readString(KEY_TOKEN)
        set(value) = writeString(KEY_TOKEN, value)

    override var username: String?
        get() = readString(KEY_USERNAME)
        set(value) = writeString(KEY_USERNAME, value)

    override var userEmail: String?
        get() = readString(KEY_USER_EMAIL)
        set(value) = writeString(KEY_USER_EMAIL, value)

    override var emailVerified: Boolean
        get() = readBoolean(KEY_EMAIL_VERIFIED, false)
        set(value) = writeBoolean(KEY_EMAIL_VERIFIED, value)

    // ---------------- 服务器地址 ----------------

    override var serverBaseUrl: String
        get() {
            val normalizedDefault = UrlNormalizer.normalizeBaseUrl(defaultBaseUrl)
                .getOrElse { HARDCODED_FALLBACK_BASE_URL }
            // 上线运营版（已内置正式域名并隐去设置入口）固定采用内置正式地址，避免旧包残留局域网 IP 导致无法连通
            if (BuildConfig.HAS_PRESET_SERVER_URL && normalizedDefault != HARDCODED_FALLBACK_BASE_URL) {
                return normalizedDefault
            }
            val stored = readString(KEY_SERVER_BASE_URL).orEmpty()
            val shouldUseDefault = stored.isBlank() ||
                (stored == HARDCODED_FALLBACK_BASE_URL && normalizedDefault != HARDCODED_FALLBACK_BASE_URL)
            val candidate = if (shouldUseDefault) normalizedDefault else stored

            return UrlNormalizer.normalizeBaseUrl(candidate).getOrElse { normalizedDefault }
        }
        set(value) {
            // 只持久化合法地址，非法输入直接忽略（UI 侧应先用 UrlNormalizer 校验并提示）
            val normalized = UrlNormalizer.normalizeBaseUrl(value).getOrNull() ?: return
            writeString(KEY_SERVER_BASE_URL, normalized)
            notifyPreferencesChanged()
        }

    override fun resetServerBaseUrlToDefault(): String {
        writeString(KEY_SERVER_BASE_URL, null)
        notifyPreferencesChanged()
        return UrlNormalizer.normalizeBaseUrl(defaultBaseUrl)
            .getOrElse { HARDCODED_FALLBACK_BASE_URL }
    }

    // ---------------- 应用实用偏好 ----------------

    override var themeMode: String
        get() = readString(KEY_THEME_MODE)?.takeIf { it in VALID_THEME_MODES } ?: DEFAULT_THEME_MODE
        set(value) {
            if (value in VALID_THEME_MODES) {
                writeString(KEY_THEME_MODE, value)
                notifyPreferencesChanged()
            }
        }

    override var appLanguage: String
        get() = readString(KEY_APP_LANGUAGE)?.let { LocaleCatalog.normalizeTag(it) }
            ?: LocaleCatalog.DEFAULT_TAG
        set(value) {
            val normalized = LocaleCatalog.normalizeTag(value)
            writeString(KEY_APP_LANGUAGE, normalized)
            notifyPreferencesChanged()
        }

    override var defaultCurrencyCode: String
        get() = readString(KEY_DEFAULT_CURRENCY_CODE)
            ?.takeIf { CurrencyCatalog.isValidCode(it) }
            ?.uppercase()
            ?: CurrencyCatalog.CNY.code
        set(value) {
            val cleaned = value.trim().uppercase()
            if (CurrencyCatalog.isValidCode(cleaned)) {
                writeString(KEY_DEFAULT_CURRENCY_CODE, cleaned)
                notifyPreferencesChanged()
            }
        }

    override var currencyManuallyOverridden: Boolean
        get() = readBoolean(KEY_CURRENCY_MANUALLY_OVERRIDDEN, false)
        set(value) {
            writeBoolean(KEY_CURRENCY_MANUALLY_OVERRIDDEN, value)
            notifyPreferencesChanged()
        }

    override var languageOnboardingCompleted: Boolean
        get() = readBoolean(KEY_LANGUAGE_ONBOARDING_COMPLETED, false)
        set(value) {
            writeBoolean(KEY_LANGUAGE_ONBOARDING_COMPLETED, value)
            notifyPreferencesChanged()
        }

    override var hideAmounts: Boolean
        get() = readBoolean(KEY_HIDE_AMOUNTS, false)
        set(value) {
            writeBoolean(KEY_HIDE_AMOUNTS, value)
            notifyPreferencesChanged()
        }

    override var budgetWarningPercent: Int
        get() = readInt(KEY_BUDGET_WARNING_PERCENT, DEFAULT_BUDGET_WARNING_PERCENT)
            .coerceIn(50, 99)
        set(value) {
            writeInt(KEY_BUDGET_WARNING_PERCENT, value.coerceIn(50, 99))
            notifyPreferencesChanged()
        }

    override var defaultOcrMode: String
        get() = readString(KEY_DEFAULT_OCR_MODE)?.takeIf { it in VALID_OCR_MODES } ?: DEFAULT_OCR_MODE
        set(value) {
            if (value in VALID_OCR_MODES) {
                writeString(KEY_DEFAULT_OCR_MODE, value)
                notifyPreferencesChanged()
            }
        }

    // ---------------- OCR 引擎与 AI 视觉识图 ----------------

    override var ocrEngine: String
        get() = readString(KEY_OCR_ENGINE)?.takeIf { it in VALID_OCR_ENGINES } ?: DEFAULT_OCR_ENGINE
        set(value) {
            val normalized = value.trim()
            if (normalized in VALID_OCR_ENGINES) {
                writeString(KEY_OCR_ENGINE, normalized)
                notifyPreferencesChanged()
            }
        }

    override var ocrFallbackToLocal: Boolean
        get() = readBoolean(KEY_OCR_FALLBACK_TO_LOCAL, DEFAULT_OCR_FALLBACK_TO_LOCAL)
        set(value) {
            writeBoolean(KEY_OCR_FALLBACK_TO_LOCAL, value)
            notifyPreferencesChanged()
        }

    override var ocrVisionSource: String
        get() = readString(KEY_OCR_VISION_SOURCE)?.takeIf { it in VALID_OCR_VISION_SOURCES }
            ?: DEFAULT_OCR_VISION_SOURCE
        set(value) {
            val normalized = value.trim()
            if (normalized in VALID_OCR_VISION_SOURCES) {
                writeString(KEY_OCR_VISION_SOURCE, normalized)
                notifyPreferencesChanged()
            }
        }

    override var ocrVisionPreset: String
        get() = readString(KEY_OCR_VISION_PRESET)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_OCR_VISION_PRESET
        set(value) {
            writeString(KEY_OCR_VISION_PRESET, value.trim().ifBlank { DEFAULT_OCR_VISION_PRESET })
            notifyPreferencesChanged()
        }

    override var ocrVisionBaseUrl: String
        get() = readString(KEY_OCR_VISION_BASE_URL)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_OCR_VISION_BASE_URL
        set(value) {
            writeString(KEY_OCR_VISION_BASE_URL, value.trim().ifBlank { DEFAULT_OCR_VISION_BASE_URL })
            notifyPreferencesChanged()
        }

    override var ocrVisionApiKey: String
        get() = readString(KEY_OCR_VISION_API_KEY).orEmpty()
        set(value) {
            // 安全存储由 EncryptedSharedPreferences 负责，绝不打印该值
            writeString(KEY_OCR_VISION_API_KEY, value.trim())
            notifyPreferencesChanged()
        }

    override var ocrVisionModelName: String
        get() = readStringAllowEmpty(KEY_OCR_VISION_MODEL_NAME, "")
        set(value) {
            writeString(KEY_OCR_VISION_MODEL_NAME, value.trim())
            notifyPreferencesChanged()
        }

    override var defaultExpenseCategory: String
        get() = readStringAllowEmpty(KEY_DEFAULT_EXPENSE_CATEGORY, DEFAULT_EXPENSE_CATEGORY)
        set(value) {
            runCatching {
                prefs.edit().putString(KEY_DEFAULT_EXPENSE_CATEGORY, value.trim()).apply()
            }
            notifyPreferencesChanged()
        }

    override var aiCustomPersonaPrompt: String
        get() = readStringAllowEmpty(KEY_AI_CUSTOM_PERSONA_PROMPT, "")
        set(value) {
            runCatching {
                prefs.edit().putString(KEY_AI_CUSTOM_PERSONA_PROMPT, value.trim().take(500)).apply()
            }
            notifyPreferencesChanged()
        }

    override var aiEnableThinking: Boolean
        get() = readBoolean(KEY_AI_ENABLE_THINKING, DEFAULT_AI_ENABLE_THINKING)
        set(value) {
            writeBoolean(KEY_AI_ENABLE_THINKING, value)
            notifyPreferencesChanged()
        }

    override var aiReasoningEffort: String
        get() = readString(KEY_AI_REASONING_EFFORT)?.takeIf { it in VALID_REASONING_EFFORTS }
            ?: DEFAULT_AI_REASONING_EFFORT
        set(value) {
            if (value in VALID_REASONING_EFFORTS) {
                writeString(KEY_AI_REASONING_EFFORT, value)
                notifyPreferencesChanged()
            }
        }

    override var aiMaxTokens: Int
        get() = readInt(KEY_AI_MAX_TOKENS, DEFAULT_AI_MAX_TOKENS)
            .coerceIn(MIN_AI_MAX_TOKENS, MAX_AI_MAX_TOKENS)
        set(value) {
            writeInt(KEY_AI_MAX_TOKENS, value.coerceIn(MIN_AI_MAX_TOKENS, MAX_AI_MAX_TOKENS))
            notifyPreferencesChanged()
        }

    override var aiTemperature: Float
        get() = readFloat(KEY_AI_TEMPERATURE, DEFAULT_AI_TEMPERATURE).coerceIn(0.0f, 2.0f)
        set(value) {
            writeFloat(KEY_AI_TEMPERATURE, value.coerceIn(0.0f, 2.0f))
            notifyPreferencesChanged()
        }

    override var userAgreementAccepted: Boolean
        get() = readBoolean(KEY_USER_AGREEMENT_ACCEPTED, false)
        set(value) {
            writeBoolean(KEY_USER_AGREEMENT_ACCEPTED, value)
            notifyPreferencesChanged()
        }

    override var initialPermissionsRequested: Boolean
        get() = readBoolean(KEY_INITIAL_PERMISSIONS_REQUESTED, false)
        set(value) {
            writeBoolean(KEY_INITIAL_PERMISSIONS_REQUESTED, value)
            notifyPreferencesChanged()
        }

    // ---------------- 本地通知、分账同步与 Widget 缓存 ----------------

    override var budgetNotifyEnabled: Boolean
        get() = readBoolean(KEY_BUDGET_NOTIFY_ENABLED, DEFAULT_BUDGET_NOTIFY_ENABLED)
        set(value) {
            writeBoolean(KEY_BUDGET_NOTIFY_ENABLED, value)
            notifyPreferencesChanged()
        }

    override var dailyReminderEnabled: Boolean
        get() = readBoolean(KEY_DAILY_REMINDER_ENABLED, false)
        set(value) {
            writeBoolean(KEY_DAILY_REMINDER_ENABLED, value)
            notifyPreferencesChanged()
        }

    override var dailyReminderHour: Int
        get() = readInt(KEY_DAILY_REMINDER_HOUR, DEFAULT_DAILY_REMINDER_HOUR).coerceIn(0, 23)
        set(value) {
            writeInt(KEY_DAILY_REMINDER_HOUR, value.coerceIn(0, 23))
            notifyPreferencesChanged()
        }

    override var dailyReminderMinute: Int
        get() = readInt(KEY_DAILY_REMINDER_MINUTE, DEFAULT_DAILY_REMINDER_MINUTE).coerceIn(0, 59)
        set(value) {
            writeInt(KEY_DAILY_REMINDER_MINUTE, value.coerceIn(0, 59))
            notifyPreferencesChanged()
        }

    override var lastBudgetAlertKey: String
        get() = readStringAllowEmpty(KEY_LAST_BUDGET_ALERT_KEY, "")
        set(value) {
            writeString(KEY_LAST_BUDGET_ALERT_KEY, value.trim())
            notifyPreferencesChanged()
        }

    override var lastSplitSelfMember: String
        get() = readStringAllowEmpty(KEY_LAST_SPLIT_SELF_MEMBER, "")
        set(value) {
            writeString(KEY_LAST_SPLIT_SELF_MEMBER, value.trim())
            notifyPreferencesChanged()
        }

    override var widgetMonthLabel: String
        get() = readStringAllowEmpty(KEY_WIDGET_MONTH_LABEL, "")
        set(value) {
            writeString(KEY_WIDGET_MONTH_LABEL, value)
        }

    override var widgetExpenseCents: Long
        get() = readLong(KEY_WIDGET_EXPENSE_CENTS, 0L)
        set(value) {
            writeLong(KEY_WIDGET_EXPENSE_CENTS, value)
        }

    override var widgetRemainingCents: Long
        get() = readLong(KEY_WIDGET_REMAINING_CENTS, 0L)
        set(value) {
            writeLong(KEY_WIDGET_REMAINING_CENTS, value)
        }

    override var widgetDailyAvailableCents: Long
        get() = readLong(KEY_WIDGET_DAILY_AVAILABLE_CENTS, 0L)
        set(value) {
            writeLong(KEY_WIDGET_DAILY_AVAILABLE_CENTS, value)
        }

    override var widgetBudgetLimitCents: Long
        get() = readLong(KEY_WIDGET_BUDGET_LIMIT_CENTS, 0L)
        set(value) {
            writeLong(KEY_WIDGET_BUDGET_LIMIT_CENTS, value)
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
                .remove(KEY_USER_EMAIL)
                .remove(KEY_EMAIL_VERIFIED)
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

    private fun readStringAllowEmpty(key: String, defaultValue: String): String = runCatching {
        prefs.getString(key, defaultValue) ?: defaultValue
    }.getOrDefault(defaultValue)

    private fun readInt(key: String, defaultValue: Int): Int = runCatching {
        prefs.getInt(key, defaultValue)
    }.getOrDefault(defaultValue)

    private fun writeInt(key: String, value: Int) {
        runCatching { prefs.edit().putInt(key, value).apply() }
    }

    private fun readBoolean(key: String, defaultValue: Boolean): Boolean = runCatching {
        prefs.getBoolean(key, defaultValue)
    }.getOrDefault(defaultValue)

    private fun writeBoolean(key: String, value: Boolean) {
        runCatching { prefs.edit().putBoolean(key, value).apply() }
    }

    private fun readFloat(key: String, defaultValue: Float): Float = runCatching {
        prefs.getFloat(key, defaultValue)
    }.getOrDefault(defaultValue)

    private fun writeFloat(key: String, value: Float) {
        runCatching { prefs.edit().putFloat(key, value).apply() }
    }

    private fun readLong(key: String, defaultValue: Long): Long = runCatching {
        prefs.getLong(key, defaultValue)
    }.getOrDefault(defaultValue)

    private fun writeLong(key: String, value: Long) {
        runCatching { prefs.edit().putLong(key, value).apply() }
    }

    companion object {
        const val ENCRYPTED_PREFS_FILE = "campus_ledger_secure_prefs"
        const val FALLBACK_PREFS_FILE = "campus_ledger_prefs"

        const val DEFAULT_AI_PROVIDER_PRESET = "deepseek"
        const val DEFAULT_AI_BASE_URL = "https://api.deepseek.com/v1"
        const val DEFAULT_AI_MODEL_NAME = "deepseek-chat"
        const val DEFAULT_AI_PERSONA = "rational"
        const val DEFAULT_AI_DESENSITIZED = true
        const val DEFAULT_AI_ENABLE_THINKING = true
        const val DEFAULT_AI_REASONING_EFFORT = "medium"
        const val DEFAULT_AI_MAX_TOKENS = 8192
        const val MIN_AI_MAX_TOKENS = 512
        const val MAX_AI_MAX_TOKENS = 65536
        const val DEFAULT_AI_TEMPERATURE = 0.7f
        const val DEFAULT_THEME_MODE = "system"
        const val DEFAULT_BUDGET_WARNING_PERCENT = 80
        const val DEFAULT_OCR_MODE = "auto"
        const val DEFAULT_EXPENSE_CATEGORY = "餐饮"

        /** OCR 引擎：默认优先 AI 视觉识图 */
        const val DEFAULT_OCR_ENGINE = "ai"
        const val DEFAULT_OCR_FALLBACK_TO_LOCAL = true
        const val DEFAULT_BUDGET_NOTIFY_ENABLED = true
        const val DEFAULT_DAILY_REMINDER_HOUR = 21
        const val DEFAULT_DAILY_REMINDER_MINUTE = 30
        const val DEFAULT_OCR_VISION_SOURCE = "follow_analysis"
        const val DEFAULT_OCR_VISION_PRESET = "deepseek"
        const val DEFAULT_OCR_VISION_BASE_URL = "https://api.deepseek.com/v1"
        const val DEFAULT_OCR_VISION_API_KEY = ""
        const val DEFAULT_OCR_VISION_MODEL_NAME = ""

        val VALID_OCR_ENGINES = setOf("ai", "local")
        val VALID_OCR_VISION_SOURCES = setOf("follow_analysis", "custom")

        private val VALID_THEME_MODES = setOf("system", "light", "dark")
        private val VALID_OCR_MODES = setOf("auto", "receipt", "takeout")
        private val VALID_REASONING_EFFORTS = setOf("low", "medium", "high", "max")

        private const val HARDCODED_FALLBACK_BASE_URL = "http://10.0.2.2:8000/"

        private const val KEY_TOKEN = "auth_token"
        private const val KEY_USERNAME = "auth_username"
        private const val KEY_USER_EMAIL = "auth_user_email"
        private const val KEY_EMAIL_VERIFIED = "auth_email_verified"
        private const val KEY_SERVER_BASE_URL = "server_base_url"
        private const val KEY_AI_PROVIDER_PRESET = "ai_provider_preset"
        private const val KEY_AI_BASE_URL = "ai_base_url"
        private const val KEY_AI_API_KEY = "ai_api_key"
        private const val KEY_AI_MODEL_NAME = "ai_model_name"
        private const val KEY_AI_PERSONA = "ai_persona"
        private const val KEY_AI_DESENSITIZED = "ai_desensitized"
        private const val KEY_AI_ENABLE_THINKING = "ai_enable_thinking"
        private const val KEY_AI_REASONING_EFFORT = "ai_reasoning_effort"
        private const val KEY_AI_MAX_TOKENS = "ai_max_tokens"
        private const val KEY_AI_TEMPERATURE = "ai_temperature"
        private const val KEY_THEME_MODE = "app_theme_mode"
        private const val KEY_APP_LANGUAGE = "app_language_tag"
        private const val KEY_DEFAULT_CURRENCY_CODE = "app_default_currency_code"
        private const val KEY_CURRENCY_MANUALLY_OVERRIDDEN = "app_currency_manually_overridden"
        private const val KEY_LANGUAGE_ONBOARDING_COMPLETED = "app_language_onboarding_completed_v1"
        private const val KEY_HIDE_AMOUNTS = "app_hide_amounts"
        private const val KEY_BUDGET_WARNING_PERCENT = "app_budget_warning_percent"
        private const val KEY_DEFAULT_OCR_MODE = "app_default_ocr_mode"
        private const val KEY_DEFAULT_EXPENSE_CATEGORY = "app_default_expense_category"
        private const val KEY_AI_CUSTOM_PERSONA_PROMPT = "ai_custom_persona_prompt"
        private const val KEY_USER_AGREEMENT_ACCEPTED = "legal_user_agreement_accepted_v1"
        private const val KEY_INITIAL_PERMISSIONS_REQUESTED = "legal_initial_permissions_requested_v1"
        private const val KEY_OCR_ENGINE = "ocr_engine"
        private const val KEY_OCR_FALLBACK_TO_LOCAL = "ocr_fallback_to_local"
        private const val KEY_OCR_VISION_SOURCE = "ocr_vision_source"
        private const val KEY_OCR_VISION_PRESET = "ocr_vision_preset"
        private const val KEY_OCR_VISION_BASE_URL = "ocr_vision_base_url"
        private const val KEY_OCR_VISION_API_KEY = "ocr_vision_api_key"
        private const val KEY_OCR_VISION_MODEL_NAME = "ocr_vision_model_name"
        private const val KEY_BUDGET_NOTIFY_ENABLED = "app_budget_notify_enabled"
        private const val KEY_DAILY_REMINDER_ENABLED = "app_daily_reminder_enabled"
        private const val KEY_DAILY_REMINDER_HOUR = "app_daily_reminder_hour"
        private const val KEY_DAILY_REMINDER_MINUTE = "app_daily_reminder_minute"
        private const val KEY_LAST_BUDGET_ALERT_KEY = "app_last_budget_alert_key"
        private const val KEY_LAST_SPLIT_SELF_MEMBER = "app_last_split_self_member"
        private const val KEY_WIDGET_MONTH_LABEL = "widget_month_label"
        private const val KEY_WIDGET_EXPENSE_CENTS = "widget_expense_cents"
        private const val KEY_WIDGET_REMAINING_CENTS = "widget_remaining_cents"
        private const val KEY_WIDGET_DAILY_AVAILABLE_CENTS = "widget_daily_available_cents"
        private const val KEY_WIDGET_BUDGET_LIMIT_CENTS = "widget_budget_limit_cents"
    }
}
