package com.campusledger.app.data.repository

import com.campusledger.app.data.remote.ApiErrorParser
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.GroupSettlementOut
import com.campusledger.app.data.remote.dto.OcrResponse
import com.campusledger.app.data.remote.dto.SettleAllResponse
import com.campusledger.app.data.remote.dto.SplitBillCreate
import com.campusledger.app.data.remote.dto.SplitBillOut
import com.campusledger.app.data.remote.dto.SplitGroupCreate
import com.campusledger.app.data.remote.dto.SplitGroupOut
import com.campusledger.app.data.remote.dto.SplitSettlementCreate
import com.campusledger.app.data.remote.dto.SplitSettlementOut
import kotlinx.coroutines.CancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File

/** FastAPI `Form(...)` 字段需用 text/plain 的 [RequestBody] 提交，避免 Gson 套上多余引号。 */
private object FormBody {
    private val TEXT_PLAIN = "text/plain; charset=utf-8".toMediaType()

    fun of(value: String): RequestBody = value.toRequestBody(TEXT_PLAIN)
}

/**
 * 分账 / OCR 仓库。
 *
 * 关键约定：
 * - [ocrImageFile] 无论上传成功还是失败，**一定删除**本地临时压缩图（缓存目录不可无限增长）；
 * - 三个 DELETE 端点检查 `isSuccessful`，失败抛 [HttpException]；
 * - [CancellationException] 原样重抛，其他异常统一交给 [ApiErrorParser]。
 */
class SplitRepository(
    private val api: ApiService
) {

    // ---------------- OCR ----------------

    /**
     * 账单图片 OCR。
     *
     * - [engine] = "local" 时只走本地 RapidOCR，**绝不**发送任何 `ai_*` 凭据；
     * - [engine] = "ai" 时才透传视觉模型地址 / 密钥 / 模型名，
     *   [fallbackToLocal] 控制 AI 失败时后端是否自动兜底本地 OCR。
     */
    suspend fun ocrImageFile(
        file: File,
        mode: String = "auto",
        engine: String = "local",
        fallbackToLocal: Boolean = true,
        aiBaseUrl: String? = null,
        aiApiKey: String? = null,
        aiModelName: String? = null
    ): Result<OcrResponse> =
        try {
            val part = MultipartBody.Part.createFormData(
                "file",
                file.name,
                file.asRequestBody(IMAGE_JPEG)
            )
            val useAi = engine.trim().lowercase() == "ai"
            val engineBody = FormBody.of(if (useAi) "ai" else "local")
            Result.success(
                api.ocrSplitImage(
                    file = part,
                    mode = mode,
                    engine = engineBody,
                    fallbackToLocal = FormBody.of(if (fallbackToLocal) "true" else "false"),
                    aiBaseUrl = if (useAi) aiBaseUrl?.trim().orEmpty().ifBlank { null }?.let(FormBody::of) else null,
                    aiApiKey = if (useAi) aiApiKey?.trim().orEmpty().ifBlank { null }?.let(FormBody::of) else null,
                    aiModelName = if (useAi) aiModelName?.trim().orEmpty().ifBlank { null }?.let(FormBody::of) else null
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))
        } finally {
            runCatching { file.delete() }
        }

    // ---------------- 分账组 ----------------

    suspend fun listSplitGroups(): Result<List<SplitGroupOut>> =
        readCall { api.listSplitGroups() }

    suspend fun createSplitGroup(body: SplitGroupCreate): Result<SplitGroupOut> =
        writeCall { api.createSplitGroup(body) }

    suspend fun deleteSplitGroup(groupId: Int): Result<Unit> = writeCall {
        val response = api.deleteSplitGroup(groupId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    // ---------------- 组内分账单 ----------------

    suspend fun listSplitBills(groupId: Int): Result<List<SplitBillOut>> =
        readCall { api.listSplitBills(groupId) }

    /**
     * 新建分账单。
     *
     * 当 [syncToPersonalBill] 为 true 时，后端会把 [selfMemberName] 的应付金额同步写入个人账本，
     * 并在响应中回传 [SplitBillOut.syncedTransactionId]；未显式传入的字段沿用 [body] 上的值。
     */
    suspend fun createSplitBill(
        groupId: Int,
        body: SplitBillCreate,
        syncToPersonalBill: Boolean = false,
        selfMemberName: String? = null,
        personalCategory: String? = null
    ): Result<SplitBillOut> = writeCall {
        val effective = body.copy(
            syncToPersonalBill = syncToPersonalBill || body.syncToPersonalBill,
            selfMemberName = selfMemberName?.trim()?.takeIf { it.isNotEmpty() } ?: body.selfMemberName,
            personalCategory = personalCategory?.trim()?.takeIf { it.isNotEmpty() } ?: body.personalCategory
        )
        api.createSplitBill(groupId, effective)
    }

    suspend fun deleteSplitBill(billId: Int): Result<Unit> = writeCall {
        val response = api.deleteSplitBill(billId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    // ---------------- 清账 ----------------

    suspend fun getGroupSettlement(groupId: Int): Result<GroupSettlementOut> =
        readCall { api.getGroupSettlement(groupId) }

    suspend fun createSplitSettlement(
        groupId: Int,
        body: SplitSettlementCreate
    ): Result<SplitSettlementOut> = writeCall { api.createSplitSettlement(groupId, body) }

    suspend fun deleteSplitSettlement(settlementId: Int): Result<Unit> = writeCall {
        val response = api.deleteSplitSettlement(settlementId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    suspend fun settleAllGroup(groupId: Int): Result<SettleAllResponse> =
        writeCall { api.settleAllGroup(groupId) }

    // ---------------- 内部实现 ----------------

    private suspend fun <T> readCall(block: suspend () -> T): Result<T> = safeCall(block)

    private suspend fun <T> writeCall(block: suspend () -> T): Result<T> = safeCall(block)

    private suspend fun <T> safeCall(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))
        }

    companion object {
        private val IMAGE_JPEG = "image/jpeg".toMediaType()
    }
}
