package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * AI 消费顾问 DTO，严格对齐 `backend/app/schemas/ai.py`（蛇形命名）。
 */

/** 自定义 AI 连接测试请求，对应 `AiTestRequest` */
data class AiTestRequest(
    @SerializedName("base_url") val baseUrl: String = "",
    @SerializedName("api_key") val apiKey: String = "",
    @SerializedName("model_name") val modelName: String = ""
)

/** 连接测试结果，对应 `AiTestResponse` */
data class AiTestResponse(
    val ok: Boolean = false,
    @SerializedName("latency_ms") val latencyMs: Int = 0,
    val message: String = ""
)

/** 自动拉取上游模型列表请求，对应 `AiModelsRequest` */
data class AiModelsRequest(
    @SerializedName("base_url") val baseUrl: String = "",
    @SerializedName("api_key") val apiKey: String = ""
)

/** 上游模型列表结果，对应 `AiModelsResponse` */
data class AiModelsResponse(
    val ok: Boolean = false,
    val models: List<String> = emptyList(),
    val message: String = ""
)

/** 月度 AI 分析请求，对应 `AiAnalyzeRequest`（persona ∈ gentle/rational/roast/custom） */
data class AiAnalyzeRequest(
    @SerializedName("year_month") val yearMonth: String? = null,
    val persona: String = "rational",
    @SerializedName("custom_persona_prompt") val customPersonaPrompt: String? = null,
    val desensitized: Boolean = true,
    @SerializedName("use_offline_fallback") val useOfflineFallback: Boolean = false,
    @SerializedName("base_url") val baseUrl: String? = null,
    @SerializedName("api_key") val apiKey: String? = null,
    @SerializedName("model_name") val modelName: String? = null,
    @SerializedName("enable_thinking") val enableThinking: Boolean = true,
    @SerializedName("reasoning_effort") val reasoningEffort: String = "medium",
    @SerializedName("max_tokens") val maxTokens: Int = 8192,
    val temperature: Float = 0.7f
)

/** 账单导出文件脱敏统计，对应 `RedactionStatsOut` */
data class RedactionStatsOut(
    @SerializedName("header_stripped") val headerStripped: Boolean = false,
    @SerializedName("header_lines_removed") val headerLinesRemoved: Int = 0,
    @SerializedName("phone_count") val phoneCount: Int = 0,
    @SerializedName("id_card_count") val idCardCount: Int = 0,
    @SerializedName("long_number_count") val longNumberCount: Int = 0,
    @SerializedName("email_count") val emailCount: Int = 0,
    @SerializedName("address_count") val addressCount: Int = 0,
    @SerializedName("personal_transfer_count") val personalTransferCount: Int = 0,
    @SerializedName("total_redacted") val totalRedacted: Int = 0
)

/** 脱敏后的单条账单预览，对应 `DesensitizedBillRowOut` */
data class DesensitizedBillRowOut(
    val date: String = "",
    val direction: String = "expense",
    val category: String = "",
    @SerializedName("redacted_desc") val redactedDesc: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0
)

/** 账单文件脱敏预览响应，对应 `FileDesensitizePreviewOut` */
data class FileDesensitizePreviewOut(
    @SerializedName("detected_source") val detectedSource: String = "",
    @SerializedName("date_range") val dateRange: String = "",
    @SerializedName("total_rows") val totalRows: Int = 0,
    @SerializedName("skipped_count") val skippedCount: Int = 0,
    @SerializedName("summary_stats") val summaryStats: Map<String, Any?> = emptyMap(),
    @SerializedName("redaction_stats") val redactionStats: RedactionStatsOut = RedactionStatsOut(),
    @SerializedName("preview_rows") val previewRows: List<DesensitizedBillRowOut> = emptyList()
)

/** AI 分析报告输出，对应 `AIReportOut`（source_type ∈ monthly_db/exported_file） */
data class AIReportOut(
    val id: Int = 0,
    @SerializedName("year_month") val yearMonth: String = "",
    val title: String = "",
    @SerializedName("source_type") val sourceType: String = "monthly_db",
    @SerializedName("model_name") val modelName: String = "",
    val persona: String = "rational",
    val desensitized: Boolean = true,
    @SerializedName("redaction_stats") val redactionStats: RedactionStatsOut? = null,
    val summary: Map<String, Any?> = emptyMap(),
    @SerializedName("report_markdown") val reportMarkdown: String = "",
    @SerializedName("created_at") val createdAt: String = ""
) {
    /** 列表展示用标题：空标题自动回退为「YYYY-MM 消费复盘」 */
    val displayTitle: String
        get() = title.trim().ifBlank { "$yearMonth 消费复盘" }
}

/** AI 报告重命名请求，对应 `AiReportRenameRequest` */
data class AiReportRenameRequest(
    val title: String = ""
)
