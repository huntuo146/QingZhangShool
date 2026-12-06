package com.campusledger.app.data.repository

import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.data.remote.ApiErrorParser
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillListResponse
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.BillPatchResponse
import com.campusledger.app.data.remote.dto.BudgetOut
import com.campusledger.app.data.remote.dto.BudgetUpsertRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.CustomCategoryCreate
import com.campusledger.app.data.remote.dto.CustomCategoryOut
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException

/**
 * 账单 / 分类 / 预算 / 月度洞察仓库。
 *
 * 跨页面联动：[dataVersion] 是全局数据版本号，任何写操作成功后自增，
 * 洞察页与账单页各自 `LaunchedEffect(dataVersion)` 即可自动刷新。
 *
 * 统一约定：[CancellationException] 原样重抛，其他异常转成
 * `Result.failure(IllegalStateException(用户可读文案, 原异常))`。
 */
class BillRepository(
    private val api: ApiService
) {

    private val _dataVersion = MutableStateFlow(0L)

    /** 数据版本号：写操作成功后自增，供页面观察刷新 */
    val dataVersion: StateFlow<Long> = _dataVersion.asStateFlow()

    /** 外部（如演示数据载入后）也可主动通知刷新 */
    fun notifyDataChanged() {
        _dataVersion.update { it + 1 }
    }

    // ---------------- 查询 ----------------

    suspend fun getMonthlyAnalytics(month: String? = null): Result<MonthlyAnalyticsOut> =
        readCall { api.getMonthlyAnalytics(month) }

    suspend fun listBills(
        month: String? = null,
        category: String? = null,
        direction: String? = null,
        limit: Int = 100,
        offset: Int = 0
    ): Result<BillListResponse> =
        readCall { api.listBills(month, category, direction, limit, offset) }

    suspend fun listCategories(): Result<CategoriesResponse> = readCall { api.listCategories() }

    suspend fun getBudget(month: String? = null): Result<BudgetOut> = readCall { api.getBudget(month) }

    // ---------------- 写操作（成功后自增数据版本） ----------------

    suspend fun createBill(request: BillCreateRequest): Result<BillOut> =
        writeCall { api.createBill(request) }

    suspend fun patchBill(billId: Int, request: BillPatchRequest): Result<BillPatchResponse> =
        writeCall { api.patchBill(billId, request) }

    suspend fun deleteBill(billId: Int): Result<Unit> = writeCall {
        val response = api.deleteBill(billId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    suspend fun createCategory(direction: String, name: String): Result<CustomCategoryOut> =
        writeCall { api.createCategory(CustomCategoryCreate(direction = direction, name = name)) }

    suspend fun deleteCategory(categoryId: Int): Result<Unit> = writeCall {
        val response = api.deleteCategory(categoryId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    suspend fun upsertBudget(yearMonth: String, limitCents: Int): Result<BudgetOut> =
        writeCall {
            api.upsertBudget(BudgetUpsertRequest(yearMonth = yearMonth, limitCents = limitCents))
        }

    // ---------------- 文件导入 ----------------

    /**
     * 上传账单文件字节。先本地校验（扩展名 / 空文件 / 10MB 上限），
     * 通过后才构造 multipart 提交，成功后自增数据版本。
     */
    suspend fun importBillBytes(fileName: String, bytes: ByteArray): Result<ImportResult> {
        val validation = BillFileValidator.validate(fileName, bytes.size.toLong())
        val validName = validation.getOrNull()
            ?: return Result.failure(
                validation.exceptionOrNull() ?: IllegalArgumentException("文件校验失败")
            )

        val mediaType = when (validName.substringAfterLast('.').lowercase()) {
            "csv" -> "text/csv"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }.toMediaTypeOrNull()

        return writeCall {
            val part = MultipartBody.Part.createFormData(
                "file",
                validName,
                bytes.toRequestBody(mediaType)
            )
            api.importBills(part)
        }
    }

    // ---------------- 内部实现 ----------------

    private suspend fun <T> readCall(block: suspend () -> T): Result<T> = safeCall(block)

    private suspend fun <T> writeCall(block: suspend () -> T): Result<T> {
        val result = safeCall(block)
        if (result.isSuccess) {
            notifyDataChanged()
        }
        return result
    }

    private suspend fun <T> safeCall(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))
        }
}
