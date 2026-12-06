package com.campusledger.app.data.remote

import com.campusledger.app.data.remote.dto.CredentialsRequest
import com.campusledger.app.data.remote.dto.DemoClearResponse
import com.campusledger.app.data.remote.dto.DemoLoadResponse
import com.campusledger.app.data.remote.dto.TokenResponse
import com.campusledger.app.data.remote.dto.UserOut
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST

/** `GET /health` 的响应体 */
data class HealthResponse(
    val status: String = "",
    val version: String = ""
)

/**
 * 后端接口定义。
 *
 * 注意：所有相对路径**不带前导 `/`**，以便配合 `DynamicBaseUrlInterceptor`
 * 把自定义 base URL 的前缀路径段（如 `/ledger/`）正确拼接进来。
 */
interface ApiService {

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
}
