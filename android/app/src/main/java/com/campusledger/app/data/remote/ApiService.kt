package com.campusledger.app.data.remote

import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillListResponse
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.BillPatchResponse
import com.campusledger.app.data.remote.dto.BudgetOut
import com.campusledger.app.data.remote.dto.BudgetUpsertRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.CredentialsRequest
import com.campusledger.app.data.remote.dto.CustomCategoryCreate
import com.campusledger.app.data.remote.dto.CustomCategoryOut
import com.campusledger.app.data.remote.dto.DemoClearResponse
import com.campusledger.app.data.remote.dto.DemoLoadResponse
import com.campusledger.app.data.remote.dto.AIReportOut
import com.campusledger.app.data.remote.dto.AiAnalyzeRequest
import com.campusledger.app.data.remote.dto.AiModelsRequest
import com.campusledger.app.data.remote.dto.AiModelsResponse
import com.campusledger.app.data.remote.dto.AiReportRenameRequest
import com.campusledger.app.data.remote.dto.AiTestRequest
import com.campusledger.app.data.remote.dto.AiTestResponse
import com.campusledger.app.data.remote.dto.FileDesensitizePreviewOut
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.data.remote.dto.OcrResponse
import com.campusledger.app.data.remote.dto.SettleAllResponse
import com.campusledger.app.data.remote.dto.SplitBillCreate
import com.campusledger.app.data.remote.dto.SplitBillOut
import com.campusledger.app.data.remote.dto.SplitGroupCreate
import com.campusledger.app.data.remote.dto.SplitGroupOut
import com.campusledger.app.data.remote.dto.SplitSettlementCreate
import com.campusledger.app.data.remote.dto.SplitSettlementOut
import com.campusledger.app.data.remote.dto.GroupSettlementOut
import com.campusledger.app.data.remote.dto.TokenResponse
import com.campusledger.app.data.remote.dto.UserOut
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** `GET /health` 的响应体 */
data class HealthResponse(
    val status: String = "",
    val version: String = ""
)

/**
 * 后端接口定义。
 *
 * 注意：
 * - 所有相对路径**不带前导 `/`**，以便配合 `DynamicBaseUrlInterceptor` 把自定义
 *   base URL 的前缀路径段（如 `/ledger/`）正确拼接进来。
 * - 所有 `DELETE` 端点返回 `Response<Unit>`，避免 Gson 解析 204 空响应体报错。
 */
interface ApiService {

    // ---------------- 健康检查 ----------------

    @GET("health")
    suspend fun health(): HealthResponse

    // ---------------- 认证 ----------------

    @POST("api/v1/auth/register")
    suspend fun register(@Body body: CredentialsRequest): TokenResponse

    @POST("api/v1/auth/login")
    suspend fun login(@Body body: CredentialsRequest): TokenResponse

    @GET("api/v1/auth/me")
    suspend fun me(): UserOut

    // ---------------- 演示数据 ----------------

    @POST("api/v1/demo/load")
    suspend fun loadDemoData(): DemoLoadResponse

    @DELETE("api/v1/demo/clear")
    suspend fun clearDemoData(): DemoClearResponse

    // ---------------- 账单 ----------------

    @Multipart
    @POST("api/v1/bills/import")
    suspend fun importBills(@Part file: MultipartBody.Part): ImportResult

    @GET("api/v1/bills")
    suspend fun listBills(
        @Query("month") month: String? = null,
        @Query("category") category: String? = null,
        @Query("direction") direction: String? = null,
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0
    ): BillListResponse

    @POST("api/v1/bills")
    suspend fun createBill(@Body body: BillCreateRequest): BillOut

    @PATCH("api/v1/bills/{id}")
    suspend fun patchBill(@Path("id") billId: Int, @Body body: BillPatchRequest): BillPatchResponse

    @DELETE("api/v1/bills/{id}")
    suspend fun deleteBill(@Path("id") billId: Int): Response<Unit>

    // ---------------- 自定义分类 ----------------

    @GET("api/v1/categories")
    suspend fun listCategories(): CategoriesResponse

    @POST("api/v1/categories")
    suspend fun createCategory(@Body body: CustomCategoryCreate): CustomCategoryOut

    @DELETE("api/v1/categories/{id}")
    suspend fun deleteCategory(@Path("id") categoryId: Int): Response<Unit>

    // ---------------- 预算 ----------------

    @GET("api/v1/budget")
    suspend fun getBudget(@Query("month") month: String? = null): BudgetOut

    @PUT("api/v1/budget")
    suspend fun upsertBudget(@Body body: BudgetUpsertRequest): BudgetOut

    // ---------------- 月度洞察 ----------------

    @GET("api/v1/analytics/monthly")
    suspend fun getMonthlyAnalytics(@Query("month") month: String? = null): MonthlyAnalyticsOut

    // ---------------- 分账 / OCR ----------------

    @Multipart
    @POST("api/v1/splits/ocr")
    suspend fun ocrSplitImage(
        @Part file: MultipartBody.Part,
        @Query("mode") mode: String = "auto",
        @Part("engine") engine: RequestBody? = null,
        @Part("fallback_to_local") fallbackToLocal: RequestBody? = null,
        @Part("ai_base_url") aiBaseUrl: RequestBody? = null,
        @Part("ai_api_key") aiApiKey: RequestBody? = null,
        @Part("ai_model_name") aiModelName: RequestBody? = null
    ): OcrResponse

    @GET("api/v1/splits/groups")
    suspend fun listSplitGroups(): List<SplitGroupOut>

    @POST("api/v1/splits/groups")
    suspend fun createSplitGroup(@Body body: SplitGroupCreate): SplitGroupOut

    @DELETE("api/v1/splits/groups/{id}")
    suspend fun deleteSplitGroup(@Path("id") groupId: Int): Response<Unit>

    @GET("api/v1/splits/groups/{id}/bills")
    suspend fun listSplitBills(@Path("id") groupId: Int): List<SplitBillOut>

    @POST("api/v1/splits/groups/{id}/bills")
    suspend fun createSplitBill(
        @Path("id") groupId: Int,
        @Body body: SplitBillCreate
    ): SplitBillOut

    @DELETE("api/v1/splits/bills/{id}")
    suspend fun deleteSplitBill(@Path("id") billId: Int): Response<Unit>

    @GET("api/v1/splits/groups/{id}/settlement")
    suspend fun getGroupSettlement(@Path("id") groupId: Int): GroupSettlementOut

    @POST("api/v1/splits/groups/{id}/settlements")
    suspend fun createSplitSettlement(
        @Path("id") groupId: Int,
        @Body body: SplitSettlementCreate
    ): SplitSettlementOut

    @DELETE("api/v1/splits/settlements/{id}")
    suspend fun deleteSplitSettlement(@Path("id") settlementId: Int): Response<Unit>

    @POST("api/v1/splits/groups/{id}/settle-all")
    suspend fun settleAllGroup(@Path("id") groupId: Int): SettleAllResponse

    // ---------------- AI 消费顾问 ----------------

    @POST("api/v1/ai/test")
    suspend fun testAiConnection(@Body body: AiTestRequest): AiTestResponse

    @POST("api/v1/ai/models")
    suspend fun fetchAiModels(@Body body: AiModelsRequest): AiModelsResponse

    @POST("api/v1/ai/analyze")
    suspend fun analyzeMonthly(@Body body: AiAnalyzeRequest): AIReportOut

    @Multipart
    @POST("api/v1/ai/desensitize-file")
    suspend fun desensitizeBillFile(@Part file: MultipartBody.Part): FileDesensitizePreviewOut

    /**
     * 文件分析：`persona` / `use_offline_fallback` / `base_url` / `api_key` / `model_name`
     * 是 FastAPI `Form(...)` 参数，必须用 `RequestBody`（text/plain）提交，
     * 传普通 String 会被 Gson 套上多余引号导致 422。
     */
    @Multipart
    @POST("api/v1/ai/analyze-file")
    suspend fun analyzeBillFile(
        @Part file: MultipartBody.Part,
        @Part("persona") persona: RequestBody,
        @Part("custom_persona_prompt") customPersonaPrompt: RequestBody? = null,
        @Part("use_offline_fallback") useOfflineFallback: RequestBody,
        @Part("base_url") baseUrl: RequestBody? = null,
        @Part("api_key") apiKey: RequestBody? = null,
        @Part("model_name") modelName: RequestBody? = null,
        @Part("enable_thinking") enableThinking: RequestBody? = null,
        @Part("reasoning_effort") reasoningEffort: RequestBody? = null,
        @Part("max_tokens") maxTokens: RequestBody? = null,
        @Part("temperature") temperature: RequestBody? = null
    ): AIReportOut

    @GET("api/v1/ai/reports")
    suspend fun listAiReports(@Query("limit") limit: Int = 20): List<AIReportOut>

    @PATCH("api/v1/ai/reports/{id}")
    suspend fun renameAiReport(
        @Path("id") reportId: Int,
        @Body body: AiReportRenameRequest
    ): AIReportOut

    @DELETE("api/v1/ai/reports/{id}")
    suspend fun deleteAiReport(@Path("id") reportId: Int): Response<Unit>
}
