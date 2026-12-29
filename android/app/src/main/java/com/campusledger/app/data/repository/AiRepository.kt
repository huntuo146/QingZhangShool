package com.campusledger.app.data.repository

import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.data.remote.ApiErrorParser
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.AIReportOut
import com.campusledger.app.data.remote.dto.AiAnalyzeRequest
import com.campusledger.app.data.remote.dto.AiModelsRequest
import com.campusledger.app.data.remote.dto.AiModelsResponse
import com.campusledger.app.data.remote.dto.AiPeriodAnalyzeRequest
import com.campusledger.app.data.remote.dto.AiReportRenameRequest
import com.campusledger.app.data.remote.dto.AiTestRequest
import com.campusledger.app.data.remote.dto.AiTestResponse
import com.campusledger.app.data.remote.dto.FileDesensitizePreviewOut
import com.campusledger.app.data.remote.dto.QuickParseRequest
import com.campusledger.app.data.remote.dto.QuickParseResponse
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File

/**
 * AI 消费顾问仓库：连接测试、月度分析、账单文件强脱敏预览与文件分析。
 *
 * `analyzeBillFile` 的表单字段全部使用 `text/plain; charset=utf-8` 的 [okhttp3.RequestBody]，
 * 以匹配后端 `Form(...)` 参数（普通 String 会被 Gson 套引号）。
 */
class AiRepository(
    private val api: ApiService
) {

    // ---------------- 连接测试 / 月度分析 ----------------

    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        modelName: String
    ): Result<AiTestResponse> = safeCall {
        api.testAiConnection(
            AiTestRequest(baseUrl = baseUrl, apiKey = apiKey, modelName = modelName)
        )
    }

    suspend fun fetchModels(
        baseUrl: String,
        apiKey: String
    ): Result<AiModelsResponse> = safeCall {
        api.fetchAiModels(
            AiModelsRequest(baseUrl = baseUrl, apiKey = apiKey)
        )
    }

    suspend fun analyzeMonthly(request: AiAnalyzeRequest): Result<AIReportOut> =
        safeCall { api.analyzeMonthly(request) }

    /** 年度 / 学期 AI 周期复盘（无 Key 或失败时后端自动回退离线规则简报） */
    suspend fun analyzePeriod(request: AiPeriodAnalyzeRequest): Result<AIReportOut> =
        safeCall { api.analyzePeriod(request) }

    /** 一句话 AI 速记解析（AI 优先，失败回退本地中文规则解析） */
    suspend fun quickParse(request: QuickParseRequest): Result<QuickParseResponse> =
        safeCall { api.quickParse(request) }

    // ---------------- 文件脱敏 / 文件分析 ----------------

    suspend fun desensitizeBillFile(
        fileName: String,
        bytes: ByteArray
    ): Result<FileDesensitizePreviewOut> {
        val validation = BillFileValidator.validate(fileName, bytes.size.toLong())
        val validName = validation.getOrNull()
            ?: return Result.failure(
                validation.exceptionOrNull() ?: IllegalArgumentException(
                    com.campusledger.app.core.AppStrings.get(
                        com.campusledger.app.R.string.common_file_validation_failed,
                        "文件校验失败"
                    )
                )
            )

        return safeCall { api.desensitizeBillFile(buildFilePart(validName, bytes)) }
    }

    suspend fun desensitizeBillFile(
        fileName: String,
        file: File
    ): Result<FileDesensitizePreviewOut> {
        val validation = BillFileValidator.validate(fileName, file.length())
        val validName = validation.getOrNull()
            ?: return Result.failure(
                validation.exceptionOrNull() ?: IllegalArgumentException(
                    com.campusledger.app.core.AppStrings.get(
                        com.campusledger.app.R.string.common_file_validation_failed,
                        "文件校验失败"
                    )
                )
            )

        return safeCall { api.desensitizeBillFile(buildFilePart(validName, file)) }
    }

    suspend fun analyzeBillFile(
        fileName: String,
        bytes: ByteArray,
        persona: String,
        customPersonaPrompt: String? = null,
        useOfflineFallback: Boolean,
        baseUrl: String? = null,
        apiKey: String? = null,
        modelName: String? = null,
        enableThinking: Boolean = true,
        reasoningEffort: String = "medium",
        maxTokens: Int = 8192,
        temperature: Float = 0.7f
    ): Result<AIReportOut> {
        val validation = BillFileValidator.validate(fileName, bytes.size.toLong())
        val validName = validation.getOrNull()
            ?: return Result.failure(
                validation.exceptionOrNull() ?: IllegalArgumentException(
                    com.campusledger.app.core.AppStrings.get(
                        com.campusledger.app.R.string.common_file_validation_failed,
                        "文件校验失败"
                    )
                )
            )

        return analyzeBillPart(
            filePart = buildFilePart(validName, bytes),
            persona = persona,
            customPersonaPrompt = customPersonaPrompt,
            useOfflineFallback = useOfflineFallback,
            baseUrl = baseUrl,
            apiKey = apiKey,
            modelName = modelName,
            enableThinking = enableThinking,
            reasoningEffort = reasoningEffort,
            maxTokens = maxTokens,
            temperature = temperature
        )
    }

    suspend fun analyzeBillFile(
        fileName: String,
        file: File,
        persona: String,
        customPersonaPrompt: String? = null,
        useOfflineFallback: Boolean,
        baseUrl: String? = null,
        apiKey: String? = null,
        modelName: String? = null,
        enableThinking: Boolean = true,
        reasoningEffort: String = "medium",
        maxTokens: Int = 8192,
        temperature: Float = 0.7f
    ): Result<AIReportOut> {
        val validation = BillFileValidator.validate(fileName, file.length())
        val validName = validation.getOrNull()
            ?: return Result.failure(
                validation.exceptionOrNull() ?: IllegalArgumentException(
                    com.campusledger.app.core.AppStrings.get(
                        com.campusledger.app.R.string.common_file_validation_failed,
                        "文件校验失败"
                    )
                )
            )

        return analyzeBillPart(
            filePart = buildFilePart(validName, file),
            persona = persona,
            customPersonaPrompt = customPersonaPrompt,
            useOfflineFallback = useOfflineFallback,
            baseUrl = baseUrl,
            apiKey = apiKey,
            modelName = modelName,
            enableThinking = enableThinking,
            reasoningEffort = reasoningEffort,
            maxTokens = maxTokens,
            temperature = temperature
        )
    }

    private suspend fun analyzeBillPart(
        filePart: MultipartBody.Part,
        persona: String,
        customPersonaPrompt: String?,
        useOfflineFallback: Boolean,
        baseUrl: String?,
        apiKey: String?,
        modelName: String?,
        enableThinking: Boolean,
        reasoningEffort: String,
        maxTokens: Int,
        temperature: Float
    ): Result<AIReportOut> {
        // 离线模式不发送任何在线凭据
        val effectiveBaseUrl = if (useOfflineFallback) null else baseUrl
        val effectiveApiKey = if (useOfflineFallback) null else apiKey
        val effectiveModelName = if (useOfflineFallback) null else modelName
        val effectiveCustomPrompt = customPersonaPrompt?.trim()?.takeIf { it.isNotEmpty() }

        return safeCall {
            api.analyzeBillFile(
                file = filePart,
                persona = persona.toRequestBody(TEXT_PLAIN),
                customPersonaPrompt = effectiveCustomPrompt?.toRequestBody(TEXT_PLAIN),
                useOfflineFallback = useOfflineFallback.toString().toRequestBody(TEXT_PLAIN),
                baseUrl = effectiveBaseUrl?.takeIf { it.isNotBlank() }?.toRequestBody(TEXT_PLAIN),
                apiKey = effectiveApiKey?.takeIf { it.isNotBlank() }?.toRequestBody(TEXT_PLAIN),
                modelName = effectiveModelName?.takeIf { it.isNotBlank() }?.toRequestBody(TEXT_PLAIN),
                enableThinking = enableThinking.toString().toRequestBody(TEXT_PLAIN),
                reasoningEffort = reasoningEffort.toRequestBody(TEXT_PLAIN),
                maxTokens = maxTokens.toString().toRequestBody(TEXT_PLAIN),
                temperature = String.format(java.util.Locale.US, "%.2f", temperature).toRequestBody(TEXT_PLAIN)
            )
        }
    }

    // ---------------- 历史报告 ----------------

    suspend fun listReports(limit: Int = 20): Result<List<AIReportOut>> =
        safeCall { api.listAiReports(limit) }

    /** 重命名报告：后端 `PATCH /api/v1/ai/reports/{id}`，空标题会 422 */
    suspend fun renameReport(reportId: Int, title: String): Result<AIReportOut> =
        safeCall { api.renameAiReport(reportId, AiReportRenameRequest(title = title)) }

    /** 删除报告：后端 204 空响应体，必须检查 `isSuccessful` */
    suspend fun deleteReport(reportId: Int): Result<Unit> = safeCall {
        val response = api.deleteAiReport(reportId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    // ---------------- 内部 ----------------

    private fun buildFilePart(fileName: String, bytes: ByteArray): MultipartBody.Part {
        val mediaType: MediaType? = when (fileName.substringAfterLast('.').lowercase()) {
            "csv" -> "text/csv"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }.toMediaTypeOrNull()

        return MultipartBody.Part.createFormData(
            "file",
            fileName,
            bytes.toRequestBody(mediaType)
        )
    }

    private fun buildFilePart(fileName: String, file: File): MultipartBody.Part {
        val mediaType: MediaType? = when (fileName.substringAfterLast('.').lowercase()) {
            "csv" -> "text/csv"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }.toMediaTypeOrNull()

        return MultipartBody.Part.createFormData(
            "file",
            fileName,
            file.asRequestBody(mediaType)
        )
    }

    private suspend fun <T> safeCall(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))
        }

    companion object {
        private val TEXT_PLAIN = "text/plain; charset=utf-8".toMediaType()
    }
}
