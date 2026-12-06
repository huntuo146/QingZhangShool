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
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.data.remote.dto.TokenResponse
import com.campusledger.app.data.remote.dto.UserOut
import okhttp3.MultipartBody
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
}
