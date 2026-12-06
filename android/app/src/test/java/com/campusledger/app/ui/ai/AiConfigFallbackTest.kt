package com.campusledger.app.ui.ai

import com.campusledger.app.core.AppPreferences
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
        override var aiTemperature: Float = 0.7f
    ) : AppPreferences {
        override fun clearSession() {
            token = null
            username = null
        }
    }
}
