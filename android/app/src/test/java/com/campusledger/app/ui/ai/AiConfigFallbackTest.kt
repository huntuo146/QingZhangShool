package com.campusledger.app.ui.ai

import com.campusledger.app.core.AppPreferences
import com.campusledger.app.data.remote.dto.AIReportOut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [AiPresets] 未配 Key 兜底与预设切换的纯 JVM 单测（Review Focus #5）。
 */
class AiConfigFallbackTest {

    @Test
    fun missingApiKeyBlocksOnlineAnalyzeAndGuidesFallback() {
        val prefs = InMemoryAppPreferences(aiApiKey = "")

        val plan = AiPresets.buildMonthlyAnalyzePlan(
            prefs = prefs,
            yearMonth = "2024-05",
            persona = AiPresets.PERSONA_RATIONAL,
            forceOfflineFallback = false
        )

        val missing = plan as? AiAnalyzePlan.MissingApiKey
        assertNotNull("未配置 Key 时应拦截在线分析，实际：$plan", missing)
        assertTrue(missing!!.message.contains("API Key"))
    }

    @Test
    fun offlineFallbackAllowedWithoutApiKey() {
        val prefs = InMemoryAppPreferences(aiApiKey = "")

        val plan = AiPresets.buildMonthlyAnalyzePlan(
            prefs = prefs,
            yearMonth = "2024-05",
            persona = AiPresets.PERSONA_GENTLE,
            forceOfflineFallback = true
        )

        val ready = plan as? AiAnalyzePlan.Ready
        assertNotNull("离线简报无需 Key，实际：$plan", ready)
        val request = ready!!.request
        assertTrue(request.useOfflineFallback)
        assertNull(request.apiKey)
        assertNull(request.baseUrl)
        assertNull(request.modelName)
        assertEquals("2024-05", request.yearMonth)
        assertEquals(AiPresets.PERSONA_GENTLE, request.persona)
    }

    @Test
    fun validOnlineConfigBuildsRequestWithUserKeyAndDesensitizedDefault() {
        val prefs = InMemoryAppPreferences(
            aiApiKey = "sk-test-key",
            aiBaseUrl = "https://api.deepseek.com/v1/",
            aiModelName = "deepseek-chat"
        )

        val plan = AiPresets.buildMonthlyAnalyzePlan(
            prefs = prefs,
            yearMonth = "2024-12",
            persona = AiPresets.PERSONA_ROAST,
            forceOfflineFallback = false
        )

        val ready = plan as? AiAnalyzePlan.Ready
        assertNotNull("合法配置应返回 Ready，实际：$plan", ready)
        val request = ready!!.request
        assertEquals("sk-test-key", request.apiKey)
        assertEquals("deepseek-chat", request.modelName)
        // 发送给后端的 Base URL 去掉尾部斜杠
        assertEquals("https://api.deepseek.com/v1", request.baseUrl)
        assertTrue(!request.useOfflineFallback)
        // 默认开启隐私脱敏与思考模式、Max Tokens 默认 8192
        assertTrue(request.desensitized)
        assertTrue(request.enableThinking)
        assertEquals(AiPresets.EFFORT_MEDIUM, request.reasoningEffort)
        assertEquals(8192, request.maxTokens)
        assertEquals(0.7f, request.temperature, 0.001f)
    }

    @Test
    fun customThinkingEffortAndMaxTokensPropagateToRequests() {
        val prefs = InMemoryAppPreferences(
            aiApiKey = "sk-test-key",
            aiBaseUrl = "https://api.deepseek.com/v1",
            aiModelName = "deepseek-reasoner",
            aiEnableThinking = true,
            aiReasoningEffort = AiPresets.EFFORT_MAX,
            aiMaxTokens = 16384,
            aiTemperature = 0.4f
        )

        val plan = AiPresets.buildMonthlyAnalyzePlan(
            prefs = prefs,
            yearMonth = "2026-12",
            persona = AiPresets.PERSONA_RATIONAL,
            forceOfflineFallback = false
        ) as AiAnalyzePlan.Ready

        assertTrue(plan.request.enableThinking)
        assertEquals(AiPresets.EFFORT_MAX, plan.request.reasoningEffort)
        assertEquals(16384, plan.request.maxTokens)
        assertEquals(0.4f, plan.request.temperature, 0.001f)

        val fileCfg = AiPresets.buildFileAnalyzeConfig(prefs, forceOfflineFallback = false) as AiFileAnalyzeConfig.Ready
        assertTrue(fileCfg.enableThinking)
        assertEquals(AiPresets.EFFORT_MAX, fileCfg.reasoningEffort)
        assertEquals(16384, fileCfg.maxTokens)
        assertEquals(0.4f, fileCfg.temperature, 0.001f)
    }

    @Test
    fun invalidAiBaseUrlRejectedBeforeRequest() {
        val prefs = InMemoryAppPreferences(
            aiApiKey = "sk-test-key",
            aiBaseUrl = "ftp://bad",
            aiModelName = "deepseek-chat"
        )

        val plan = AiPresets.buildMonthlyAnalyzePlan(
            prefs = prefs,
            yearMonth = "2024-05",
            persona = AiPresets.PERSONA_RATIONAL,
            forceOfflineFallback = false
        )

        val invalid = plan as? AiAnalyzePlan.InvalidConfig
        assertNotNull("非法 Base URL 应被拦截，实际：$plan", invalid)
        assertTrue(invalid!!.message.contains("Base URL"))
    }

    @Test
    fun presetSwitchUpdatesBaseUrlAndModelWithoutClearingKeyOrDesensitized() {
        val prefs = InMemoryAppPreferences(
            aiApiKey = "sk-keep-me",
            aiProviderPreset = AiPresets.ID_DEEPSEEK,
            aiBaseUrl = "https://api.deepseek.com/v1",
            aiModelName = "deepseek-chat",
            aiDesensitized = true
        )

        val expectations = listOf(
            Triple(AiPresets.ID_QWEN, "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus"),
            Triple(AiPresets.ID_KIMI, "https://api.moonshot.cn/v1", "moonshot-v1-8k"),
            Triple(AiPresets.ID_GLM, "https://open.bigmodel.cn/api/paas/v4", "glm-4-flash"),
            Triple(AiPresets.ID_SILICONFLOW, "https://api.siliconflow.cn/v1", "Qwen/Qwen2.5-7B-Instruct"),
            Triple(AiPresets.ID_OLLAMA, "http://127.0.0.1:11434/v1", "qwen2.5:7b")
        )

        for ((presetId, expectedBaseUrl, expectedModel) in expectations) {
            val preset = AiPresets.applyPreset(prefs, presetId)

            assertEquals(presetId, preset.id)
            assertEquals(expectedBaseUrl, prefs.aiBaseUrl)
            assertEquals(expectedModel, prefs.aiModelName)
            assertEquals(presetId, prefs.aiProviderPreset)
            // Key 与脱敏开关必须保持不变
            assertEquals("sk-keep-me", prefs.aiApiKey)
            assertTrue(prefs.aiDesensitized)
        }

        // 切到"自定义"时不清空已有 Base URL / Model
        val custom = AiPresets.applyPreset(prefs, AiPresets.ID_CUSTOM)
        assertEquals(AiPresets.ID_CUSTOM, custom.id)
        assertEquals("http://127.0.0.1:11434/v1", prefs.aiBaseUrl)
        assertEquals("qwen2.5:7b", prefs.aiModelName)
        assertEquals("sk-keep-me", prefs.aiApiKey)
    }

    @Test
    fun fileAnalyzeConfigReusesApiKeyGuard() {
        val missingPrefs = InMemoryAppPreferences(aiApiKey = "")
        val missing = AiPresets.buildFileAnalyzeConfig(missingPrefs, forceOfflineFallback = false)
        assertTrue("文件分析同样需要 Key 守卫", missing is AiFileAnalyzeConfig.MissingApiKey)

        val offline = AiPresets.buildFileAnalyzeConfig(missingPrefs, forceOfflineFallback = true)
        val ready = offline as? AiFileAnalyzeConfig.Ready
        assertNotNull(ready)
        assertNull(ready!!.apiKey)
        assertTrue(ready.useOfflineFallback)
    }

    @Test
    fun resolveVisionOcrConfigFollowsAnalysisAndSupportsCustomAndLocal() {
        val prefs = InMemoryAppPreferences(
            aiApiKey = "sk-analysis-key",
            aiBaseUrl = "https://api.deepseek.com/v1/",
            aiModelName = "deepseek-chat",
            ocrVisionApiKey = "sk-vision-key",
            ocrVisionBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/",
            ocrVisionModelName = "qwen-vl-max"
        )

        // 默认：AI 引擎 + 跟随分析模型，复用分析凭据并去掉尾部斜杠
        val follow = AiPresets.resolveVisionOcrConfig(prefs)
        assertEquals(AiPresets.OCR_ENGINE_AI, follow.engine)
        assertTrue(follow.fallbackToLocal)
        assertEquals("https://api.deepseek.com/v1", follow.baseUrl)
        assertEquals("sk-analysis-key", follow.apiKey)
        assertEquals("deepseek-chat", follow.modelName)

        // 自定义：使用独立的视觉凭据
        prefs.ocrVisionSource = AiPresets.VISION_SOURCE_CUSTOM
        val custom = AiPresets.resolveVisionOcrConfig(prefs)
        assertEquals(AiPresets.OCR_ENGINE_AI, custom.engine)
        assertEquals("https://dashscope.aliyuncs.com/compatible-mode/v1", custom.baseUrl)
        assertEquals("sk-vision-key", custom.apiKey)
        assertEquals("qwen-vl-max", custom.modelName)

        // 本地：一律返回全 null 凭据，绝不外发 Key
        prefs.ocrEngine = AiPresets.OCR_ENGINE_LOCAL
        prefs.ocrFallbackToLocal = false
        val local = AiPresets.resolveVisionOcrConfig(prefs)
        assertEquals(AiPresets.OCR_ENGINE_LOCAL, local.engine)
        assertTrue(!local.fallbackToLocal)
        assertNull(local.baseUrl)
        assertNull(local.apiKey)
        assertNull(local.modelName)

        // 覆盖参数同样生效
        prefs.ocrEngine = AiPresets.OCR_ENGINE_AI
        val overridden = AiPresets.resolveVisionOcrConfig(prefs, overrideEngine = AiPresets.OCR_ENGINE_LOCAL)
        assertEquals(AiPresets.OCR_ENGINE_LOCAL, overridden.engine)
        assertNull(overridden.apiKey)
    }

    @Test
    fun reportDisplayTitleFallsBackToYearMonth() {
        val renamed = AIReportOut(id = 1, yearMonth = "2024-05", title = " 12 月食堂复盘 ")
        assertEquals("12 月食堂复盘", renamed.displayTitle)

        val blank = AIReportOut(id = 2, yearMonth = "2024-05", title = "   ")
        assertEquals("2024-05 消费复盘", blank.displayTitle)

        val empty = AIReportOut(id = 3, yearMonth = "2026-12", title = "")
        assertEquals("2026-12 消费复盘", empty.displayTitle)
    }

    /** 内存版 [AppPreferences] */
    private class InMemoryAppPreferences(
        override var token: String? = null,
        override var username: String? = null,
        override var serverBaseUrl: String = "http://10.0.2.2:8000/",
        override var aiProviderPreset: String = AiPresets.ID_DEEPSEEK,
        override var aiBaseUrl: String = "https://api.deepseek.com/v1",
        override var aiApiKey: String = "",
        override var aiModelName: String = "deepseek-chat",
        override var aiPersona: String = AiPresets.PERSONA_RATIONAL,
        override var aiDesensitized: Boolean = true,
        override var aiEnableThinking: Boolean = true,
        override var aiReasoningEffort: String = AiPresets.EFFORT_MEDIUM,
        override var aiMaxTokens: Int = 8192,
        override var aiTemperature: Float = 0.7f,
        override var ocrEngine: String = AiPresets.OCR_ENGINE_AI,
        override var ocrFallbackToLocal: Boolean = true,
        override var ocrVisionSource: String = AiPresets.VISION_SOURCE_FOLLOW,
        override var ocrVisionPreset: String = AiPresets.ID_DEEPSEEK,
        override var ocrVisionBaseUrl: String = "https://api.deepseek.com/v1",
        override var ocrVisionApiKey: String = "",
        override var ocrVisionModelName: String = ""
    ) : AppPreferences {
        override fun clearSession() {
            token = null
            username = null
        }
    }
}
