package com.campusledger.app.ui.ai

import com.campusledger.app.R
import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.UrlNormalizer
import com.campusledger.app.data.remote.dto.AiAnalyzeRequest

/** AI 服务商预设 */
data class AiProviderPreset(
    val id: String,
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val hint: String = ""
)

/** 点评风格人设选项 */
data class AiPersonaOption(
    val id: String,
    val label: String
)

/**
 * 内置多厂商 OpenAI 兼容预设 + 请求构建守卫（纯 Kotlin，可纯 JVM 单测）。
 */
object AiPresets {

    const val ID_DEEPSEEK = "deepseek"
    const val ID_QWEN = "qwen"
    const val ID_KIMI = "kimi"
    const val ID_GLM = "glm"
    const val ID_SILICONFLOW = "siliconflow"
    const val ID_OLLAMA = "ollama"
    const val ID_CUSTOM = "custom"

    const val PERSONA_GENTLE = "gentle"
    const val PERSONA_RATIONAL = "rational"
    const val PERSONA_ROAST = "roast"
    const val PERSONA_CUSTOM = "custom"

    const val EFFORT_LOW = "low"
    const val EFFORT_MEDIUM = "medium"
    const val EFFORT_HIGH = "high"
    const val EFFORT_MAX = "max"

    // OCR 引擎与视觉模型来源
    const val OCR_ENGINE_AI = "ai"
    const val OCR_ENGINE_LOCAL = "local"
    const val VISION_SOURCE_FOLLOW = "follow_analysis"
    const val VISION_SOURCE_CUSTOM = "custom"

    val reasoningEfforts: List<Pair<String, String>> = listOf(
        EFFORT_LOW to "低",
        EFFORT_MEDIUM to "中",
        EFFORT_HIGH to "高",
        EFFORT_MAX to "极限"
    )

    val maxTokensPresets: List<Int> = listOf(4096, 8192, 16384, 32768)

    val temperaturePresets: List<Pair<Float, String>> = listOf(
        0.2f to "0.2 严谨",
        0.7f to "0.7 均衡",
        1.0f to "1.0 灵动"
    )

    private val YEAR_MONTH_PATTERN = Regex("^\\d{4}-(0[1-9]|1[0-2])$")

    /** 7 个预设，按界面展示顺序排列 */
    val all: List<AiProviderPreset> = listOf(
        AiProviderPreset(
            id = ID_DEEPSEEK,
            displayName = "DeepSeek",
            defaultBaseUrl = "https://api.deepseek.com/v1",
            defaultModel = "deepseek-chat"
        ),
        AiProviderPreset(
            id = ID_QWEN,
            displayName = "通义千问 (DashScope)",
            defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
            defaultModel = "qwen-plus"
        ),
        AiProviderPreset(
            id = ID_KIMI,
            displayName = "Kimi (Moonshot)",
            defaultBaseUrl = "https://api.moonshot.cn/v1",
            defaultModel = "moonshot-v1-8k"
        ),
        AiProviderPreset(
            id = ID_GLM,
            displayName = "智谱 GLM",
            defaultBaseUrl = "https://open.bigmodel.cn/api/paas/v4",
            defaultModel = "glm-4-flash"
        ),
        AiProviderPreset(
            id = ID_SILICONFLOW,
            displayName = "硅基流动 (SiliconFlow)",
            defaultBaseUrl = "https://api.siliconflow.cn/v1",
            defaultModel = "Qwen/Qwen2.5-7B-Instruct"
        ),
        AiProviderPreset(
            id = ID_OLLAMA,
            displayName = "本地 Ollama",
            defaultBaseUrl = "http://127.0.0.1:11434/v1",
            defaultModel = "qwen2.5:7b",
            hint = "仅限本地开发或同机部署后端使用（生产云端默认拦截内网地址）"
        ),
        AiProviderPreset(
            id = ID_CUSTOM,
            displayName = "自定义 OpenAI 兼容",
            defaultBaseUrl = "",
            defaultModel = "",
            hint = "支持任意 OpenAI /chat/completions 兼容接口"
        )
    )

    val personas: List<AiPersonaOption> = listOf(
        AiPersonaOption(PERSONA_GENTLE, "温和"),
        AiPersonaOption(PERSONA_RATIONAL, "理性"),
        AiPersonaOption(PERSONA_ROAST, "毒舌"),
        AiPersonaOption(PERSONA_CUSTOM, "自定义")
    )

    fun findById(id: String): AiProviderPreset =
        all.firstOrNull { it.id == id } ?: all.first()

    fun localizedProviderName(preset: AiProviderPreset): String = when (preset.id) {
        ID_QWEN -> AppStrings.get(R.string.ai_provider_qwen, preset.displayName)
        ID_GLM -> AppStrings.get(R.string.ai_provider_glm, preset.displayName)
        ID_SILICONFLOW -> AppStrings.get(R.string.ai_provider_siliconflow, preset.displayName)
        ID_OLLAMA -> AppStrings.get(R.string.ai_provider_ollama, preset.displayName)
        ID_CUSTOM -> AppStrings.get(R.string.ai_provider_custom, preset.displayName)
        else -> preset.displayName
    }

    fun localizedProviderHint(preset: AiProviderPreset): String = when (preset.id) {
        ID_OLLAMA -> AppStrings.get(R.string.ai_provider_ollama_hint, preset.hint)
        ID_CUSTOM -> AppStrings.get(R.string.ai_provider_custom_hint, preset.hint)
        else -> preset.hint
    }

    fun personaLabel(id: String): String = when (id) {
        PERSONA_GENTLE -> AppStrings.get(R.string.ai_persona_gentle, "温和")
        PERSONA_ROAST -> AppStrings.get(R.string.ai_persona_roast, "毒舌")
        PERSONA_CUSTOM -> AppStrings.get(R.string.ai_persona_custom, "自定义")
        PERSONA_RATIONAL -> AppStrings.get(R.string.ai_persona_rational, "理性")
        else -> AppStrings.get(R.string.ai_persona_rational, "客观理性")
    }

    fun reasoningEffortLabel(effort: String): String = when (effort) {
        EFFORT_LOW -> AppStrings.get(R.string.settings_ai_effort_low, "低")
        EFFORT_HIGH -> AppStrings.get(R.string.settings_ai_effort_high, "高")
        EFFORT_MAX -> AppStrings.get(R.string.settings_ai_effort_max, "极限")
        else -> AppStrings.get(R.string.settings_ai_effort_medium, "中")
    }

    fun reasoningEffortDescription(effort: String): String = when (effort) {
        EFFORT_LOW -> AppStrings.get(
            R.string.settings_ai_effort_desc_low,
            "低：轻度快速推理，响应最快，适合日常月度速览"
        )
        EFFORT_HIGH -> AppStrings.get(
            R.string.settings_ai_effort_desc_high,
            "高：深入剖析消费结构与隐形支出，耗时略长"
        )
        EFFORT_MAX -> AppStrings.get(
            R.string.settings_ai_effort_desc_max,
            "极限：最大思考深度，建议将 Max Tokens 设为 16384 或更高"
        )
        else -> AppStrings.get(
            R.string.settings_ai_effort_desc_medium,
            "中：思考深度与生成速度兼顾（推荐）"
        )
    }

    fun generationSummary(
        enableThinking: Boolean,
        reasoningEffort: String,
        maxTokens: Int,
        temperature: Float
    ): String {
        val thinkPart = if (enableThinking) {
            AppStrings.get(
                R.string.settings_ai_think_on_fmt,
                "思考·%1\$s",
                reasoningEffortLabel(reasoningEffort)
            )
        } else {
            AppStrings.get(R.string.settings_ai_think_off, "关闭思考")
        }
        val tempText = String.format(java.util.Locale.US, "%.1f", temperature)
        return AppStrings.get(
            R.string.settings_ai_gen_summary_fmt,
            "%1\$s · %2\$d tokens · 温度 %3\$s",
            thinkPart,
            maxTokens,
            tempText
        )
    }

    /**
     * 切换预设：写入 `aiProviderPreset`；非 `custom` 预设自动回填
     * `aiBaseUrl` 与 `aiModelName`，**保留**用户已填的 `aiApiKey` 与 `aiDesensitized`。
     */
    fun applyPreset(prefs: AppPreferences, presetId: String): AiProviderPreset {
        val preset = findById(presetId)
        prefs.aiProviderPreset = preset.id
        if (preset.id != ID_CUSTOM) {
            prefs.aiBaseUrl = preset.defaultBaseUrl
            prefs.aiModelName = preset.defaultModel
        }
        return preset
    }

    // ---------------- 请求构建与守卫（Review Focus #5） ----------------

    /**
     * 月度分析计划：在线 / 离线 / 缺 Key / 配置非法。
     */
    fun buildMonthlyAnalyzePlan(
        prefs: AppPreferences,
        yearMonth: String?,
        persona: String,
        forceOfflineFallback: Boolean
    ): AiAnalyzePlan {
        val safeYearMonth = yearMonth?.trim()?.takeIf { YEAR_MONTH_PATTERN.matches(it) }
        val safePersona = persona.takeIf { id -> personas.any { it.id == id } } ?: PERSONA_RATIONAL
        val customPrompt = if (safePersona == PERSONA_CUSTOM) {
            prefs.aiCustomPersonaPrompt.trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }

        // 离线简报：绝不发送 Key / BaseUrl / Model
        if (forceOfflineFallback) {
            return AiAnalyzePlan.Ready(
                AiAnalyzeRequest(
                    yearMonth = safeYearMonth,
                    persona = safePersona,
                    customPersonaPrompt = customPrompt,
                    desensitized = prefs.aiDesensitized,
                    useOfflineFallback = true,
                    baseUrl = null,
                    apiKey = null,
                    modelName = null
                )
            )
        }

        when (val credentials = resolveOnlineCredentials(prefs)) {
            is AiAnalyzePlan.MissingApiKey -> return credentials
            is AiAnalyzePlan.InvalidConfig -> return credentials
            is AiAnalyzePlan.Ready -> Unit
        }

        val baseUrl = normalizedBaseUrl(prefs) ?: return AiAnalyzePlan.InvalidConfig(
            AppStrings.get(R.string.ai_err_invalid_base_url, "AI Base URL 无效，请填写合法的 http/https 地址")
        )

        return AiAnalyzePlan.Ready(
            AiAnalyzeRequest(
                yearMonth = safeYearMonth,
                persona = safePersona,
                customPersonaPrompt = customPrompt,
                desensitized = prefs.aiDesensitized,
                useOfflineFallback = false,
                baseUrl = baseUrl,
                apiKey = prefs.aiApiKey.trim(),
                modelName = prefs.aiModelName.trim(),
                enableThinking = prefs.aiEnableThinking,
                reasoningEffort = prefs.aiReasoningEffort,
                maxTokens = prefs.aiMaxTokens,
                temperature = prefs.aiTemperature
            )
        )
    }

    /**
     * 文件分析（multipart Form）配置：复用同一套未配 Key / 非法 URL 校验。
     */
    fun buildFileAnalyzeConfig(
        prefs: AppPreferences,
        forceOfflineFallback: Boolean
    ): AiFileAnalyzeConfig {
        if (forceOfflineFallback) {
            return AiFileAnalyzeConfig.Ready(
                baseUrl = null,
                apiKey = null,
                modelName = null,
                useOfflineFallback = true,
                enableThinking = prefs.aiEnableThinking,
                reasoningEffort = prefs.aiReasoningEffort,
                maxTokens = prefs.aiMaxTokens,
                temperature = prefs.aiTemperature
            )
        }

        when (val credentials = resolveOnlineCredentials(prefs)) {
            is AiAnalyzePlan.MissingApiKey -> return AiFileAnalyzeConfig.MissingApiKey(credentials.message)
            is AiAnalyzePlan.InvalidConfig -> return AiFileAnalyzeConfig.InvalidConfig(credentials.message)
            is AiAnalyzePlan.Ready -> Unit
        }

        val baseUrl = normalizedBaseUrl(prefs)
            ?: return AiFileAnalyzeConfig.InvalidConfig(
                AppStrings.get(R.string.ai_err_invalid_base_url, "AI Base URL 无效，请填写合法的 http/https 地址")
            )

        return AiFileAnalyzeConfig.Ready(
            baseUrl = baseUrl,
            apiKey = prefs.aiApiKey.trim(),
            modelName = prefs.aiModelName.trim(),
            useOfflineFallback = false,
            enableThinking = prefs.aiEnableThinking,
            reasoningEffort = prefs.aiReasoningEffort,
            maxTokens = prefs.aiMaxTokens,
            temperature = prefs.aiTemperature
        )
    }

    // ---------------- AI 视觉识图（OCR）配置 ----------------

    /**
     * 解析当前应使用的视觉识图配置。
     *
     * - 有效引擎为 `local`：直接走本地 RapidOCR，凭据一律为 null（绝不外发）；
     * - 有效引擎为 `ai`：`custom` 读自定义视觉配置，`follow_analysis` 跟随 AI 消费分析模型。
     */
    fun resolveVisionOcrConfig(
        prefs: AppPreferences,
        overrideEngine: String? = null
    ): VisionOcrConfig {
        val engine = (overrideEngine ?: prefs.ocrEngine).trim().lowercase()
            .takeIf { it == OCR_ENGINE_AI || it == OCR_ENGINE_LOCAL }
            ?: OCR_ENGINE_LOCAL
        val fallbackToLocal = prefs.ocrFallbackToLocal

        if (engine == OCR_ENGINE_LOCAL) {
            return VisionOcrConfig(
                engine = OCR_ENGINE_LOCAL,
                fallbackToLocal = fallbackToLocal,
                baseUrl = null,
                apiKey = null,
                modelName = null
            )
        }

        val source = prefs.ocrVisionSource.trim()
        val rawBaseUrl: String
        val rawApiKey: String
        val rawModelName: String
        if (source == VISION_SOURCE_CUSTOM) {
            rawBaseUrl = prefs.ocrVisionBaseUrl
            rawApiKey = prefs.ocrVisionApiKey
            rawModelName = prefs.ocrVisionModelName
        } else {
            rawBaseUrl = prefs.aiBaseUrl
            rawApiKey = prefs.aiApiKey
            rawModelName = prefs.aiModelName
        }

        return VisionOcrConfig(
            engine = OCR_ENGINE_AI,
            fallbackToLocal = fallbackToLocal,
            baseUrl = normalizeVisionBaseUrl(rawBaseUrl),
            apiKey = rawApiKey.trim().takeIf { it.isNotEmpty() },
            modelName = rawModelName.trim().takeIf { it.isNotEmpty() }
        )
    }

    /**
     * 切换自定义视觉服务商预设：写入 `ocrVisionPreset`，非 `custom` 预设回填
     * `ocrVisionBaseUrl` / `ocrVisionModelName`，**保留**用户已填的 `ocrVisionApiKey`。
     */
    fun applyVisionPreset(prefs: AppPreferences, presetId: String): AiProviderPreset {
        val preset = findById(presetId)
        prefs.ocrVisionPreset = preset.id
        if (preset.id != ID_CUSTOM) {
            prefs.ocrVisionBaseUrl = preset.defaultBaseUrl
            prefs.ocrVisionModelName = preset.defaultModel
        }
        return preset
    }

    /** 设置页展示用的 OCR 引擎摘要文案 */
    fun ocrEngineSummary(prefs: AppPreferences): String {
        val config = resolveVisionOcrConfig(prefs)
        if (config.engine != OCR_ENGINE_AI) {
            return AppStrings.get(R.string.ai_ocr_summary_local, "仅本地 OCR")
        }
        if (prefs.ocrVisionSource.trim() == VISION_SOURCE_CUSTOM) {
            val preset = findById(prefs.ocrVisionPreset)
            val model = config.modelName?.takeIf { it.isNotBlank() }
                ?: localizedProviderName(preset)
            return AppStrings.get(
                R.string.ai_ocr_summary_ai_custom_fmt,
                "AI 视觉（自定义 · %1\$s）",
                model
            )
        }
        return AppStrings.get(R.string.ai_ocr_summary_ai_follow, "AI 视觉（跟随分析模型）")
    }

    // ---------------- 内部 ----------------

    /** 视觉 Base URL 规范化：优先走 [UrlNormalizer]，并去掉尾部斜杠 */
    private fun normalizeVisionBaseUrl(raw: String): String? {
        val normalized = UrlNormalizer.normalizeBaseUrl(raw).getOrNull()
            ?: raw.trim()
        return normalized.trimEnd('/').takeIf { it.isNotEmpty() }
    }

    /** 校验 API Key 非空 + 模型名非空，返回统一错误 */
    private fun resolveOnlineCredentials(prefs: AppPreferences): AiAnalyzePlan {
        if (prefs.aiApiKey.trim().isEmpty()) {
            return AiAnalyzePlan.MissingApiKey(
                AppStrings.get(
                    R.string.ai_err_missing_key,
                    "尚未配置 AI API Key，可先去设置页填写，或直接生成离线规则简报"
                )
            )
        }
        if (prefs.aiModelName.trim().isEmpty()) {
            return AiAnalyzePlan.InvalidConfig(
                AppStrings.get(R.string.ai_err_missing_model, "请填写模型名称，例如 deepseek-chat")
            )
        }
        return AiAnalyzePlan.Ready(AiAnalyzeRequest())
    }

    /** 规范化后的 Base URL（去掉尾部斜杠），非法返回 null */
    private fun normalizedBaseUrl(prefs: AppPreferences): String? {
        val normalized = UrlNormalizer.normalizeBaseUrl(prefs.aiBaseUrl).getOrNull() ?: return null
        val trimmed = normalized.trimEnd('/')
        return trimmed.takeIf { it.isNotEmpty() }
    }
}

/** 月度分析请求计划 */
sealed class AiAnalyzePlan {
    data class Ready(val request: AiAnalyzeRequest) : AiAnalyzePlan()
    data class MissingApiKey(val message: String) : AiAnalyzePlan()
    data class InvalidConfig(val message: String) : AiAnalyzePlan()
}

/** 账单文件分析（multipart）所需的在线配置 */
sealed class AiFileAnalyzeConfig {
    data class Ready(
        val baseUrl: String?,
        val apiKey: String?,
        val modelName: String?,
        val useOfflineFallback: Boolean,
        val enableThinking: Boolean = true,
        val reasoningEffort: String = AiPresets.EFFORT_MEDIUM,
        val maxTokens: Int = 8192,
        val temperature: Float = 0.7f
    ) : AiFileAnalyzeConfig()

    data class MissingApiKey(val message: String) : AiFileAnalyzeConfig()
    data class InvalidConfig(val message: String) : AiFileAnalyzeConfig()
}

/** 账单图片 AI 视觉识图解析后的运行时配置 */
data class VisionOcrConfig(
    val engine: String,
    val fallbackToLocal: Boolean,
    val baseUrl: String?,
    val apiKey: String?,
    val modelName: String?
)
