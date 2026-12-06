package com.campusledger.app.data.remote

import retrofit2.http.GET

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
}
