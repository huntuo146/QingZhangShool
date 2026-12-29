package com.campusledger.app.data.repository

import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.data.remote.ApiErrorParser
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.dto.BillBatchDeleteRequest
import com.campusledger.app.data.remote.dto.BillBatchDeleteResponse
import com.campusledger.app.data.remote.dto.BillBatchUpdateRequest
import com.campusledger.app.data.remote.dto.BillBatchUpdateResponse
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillListResponse
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.BillPatchResponse
import com.campusledger.app.data.remote.dto.BudgetOut
import com.campusledger.app.data.remote.dto.BudgetUpsertRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.CategoryBudgetOut
import com.campusledger.app.data.remote.dto.CategoryBudgetUpsertRequest
import com.campusledger.app.data.remote.dto.CustomCategoryCreate
import com.campusledger.app.data.remote.dto.CustomCategoryOut
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.HttpException
import java.io.File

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
        offset: Int = 0,
        tag: String? = null,
        keyword: String? = null,
        minAmountCents: Long? = null,
        maxAmountCents: Long? = null
    ): Result<BillListResponse> =
        readCall {
            api.listBills(
                month = month,
                category = category,
                direction = direction,
                limit = limit,
                offset = offset,
                tag = tag,
                keyword = keyword,
                minAmountCents = minAmountCents,
                maxAmountCents = maxAmountCents
            )
        }

    suspend fun listTags(): Result<List<String>> = readCall { api.listBillTags() }

    suspend fun listCategories(): Result<CategoriesResponse> = readCall { api.listCategories() }

    suspend fun getBudget(month: String? = null): Result<BudgetOut> = readCall { api.getBudget(month) }

    suspend fun listCategoryBudgets(month: String? = null): Result<List<CategoryBudgetOut>> =
        readCall { api.listCategoryBudgets(month) }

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

    suspend fun batchUpdate(
        billIds: List<Int>,
        category: String? = null,
        addTags: List<String>? = null,
        replaceTags: List<String>? = null
    ): Result<BillBatchUpdateResponse> = writeCall {
        api.batchUpdateBills(
            BillBatchUpdateRequest(
                billIds = billIds,
                category = category,
                addTags = addTags,
                replaceTags = replaceTags
            )
        )
    }

    suspend fun batchDelete(billIds: List<Int>): Result<BillBatchDeleteResponse> = writeCall {
        api.batchDeleteBills(BillBatchDeleteRequest(billIds = billIds))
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

    suspend fun upsertCategoryBudget(
        yearMonth: String,
        category: String,
        limitCents: Long
    ): Result<CategoryBudgetOut> = writeCall {
        api.upsertCategoryBudget(
            CategoryBudgetUpsertRequest(
                yearMonth = yearMonth,
                category = category,
                limitCents = limitCents
            )
        )
    }

    suspend fun deleteCategoryBudget(budgetId: Int): Result<Unit> = writeCall {
        val response = api.deleteCategoryBudget(budgetId)
        if (!response.isSuccessful) {
            throw HttpException(response)
        }
    }

    /** 导出账单 CSV 字节（后端返回 UTF-8 BOM 文本），只读操作不递增数据版本 */
    suspend fun exportBillsCsv(
        month: String? = null,
        includeDemo: Boolean = false
    ): Result<ByteArray> = safeCall {
        withContext(Dispatchers.IO) {
            val response = api.exportBills(month = month, includeDemo = includeDemo)
            if (!response.isSuccessful) {
                throw HttpException(response)
            }
            val body = response.body()
                ?: throw IllegalStateException(
                    com.campusledger.app.core.AppStrings.get(
                        com.campusledger.app.R.string.err_export_empty,
                        "导出内容为空"
                    )
                )
            body.use { it.bytes() }
        }
    }

    // ---------------- 文件导入 ----------------

    /**
     * 上传账单文件字节。先本地校验（扩展名 / 空文件 / 50MB 上限），
     * 通过后才构造 multipart 提交，成功后自增数据版本。
     */
    suspend fun importBillBytes(fileName: String, bytes: ByteArray): Result<ImportResult> {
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

    /**
     * 流式上传账单本地临时文件（支持最大 50MB，零整文件内存拷贝）。
     */
    suspend fun importBillFile(fileName: String, file: File): Result<ImportResult> {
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

        val mediaType = when (validName.substringAfterLast('.').lowercase()) {
            "csv" -> "text/csv"
            else -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        }.toMediaTypeOrNull()

        return writeCall {
            val part = MultipartBody.Part.createFormData(
                "file",
                validName,
                file.asRequestBody(mediaType)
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
