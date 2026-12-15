package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * 认证与演示数据 DTO，字段严格对齐后端 Pydantic v2 Schema：
 * `backend/app/schemas/auth.py` 与 `backend/app/schemas/demo.py`（蛇形命名）。
 */

/** 注册 / 登录请求体 */
data class CredentialsRequest(
    val username: String,
    val password: String
)

/** 用户公开信息，对应 `UserOut` */
data class UserOut(
    val id: Int = 0,
    val username: String = "",
    @SerializedName("created_at") val createdAt: String = ""
)

/** 登录 / 注册成功响应，对应 `TokenResponse` */
data class TokenResponse(
    @SerializedName("access_token") val accessToken: String = "",
    @SerializedName("token_type") val tokenType: String = "bearer",
    val user: UserOut = UserOut()
)

/** 一键加载演示数据的统计结果，对应 `DemoLoadResponse` */
data class DemoLoadResponse(
    @SerializedName("transactions_created") val transactionsCreated: Int = 0,
    @SerializedName("budgets_created") val budgetsCreated: Int = 0,
    @SerializedName("split_groups_created") val splitGroupsCreated: Int = 0,
    @SerializedName("split_bills_created") val splitBillsCreated: Int = 0
)

/** 清除演示数据的统计结果，对应 `DemoClearResponse` */
data class DemoClearResponse(
    @SerializedName("transactions_deleted") val transactionsDeleted: Int = 0,
    @SerializedName("split_groups_deleted") val splitGroupsDeleted: Int = 0,
    @SerializedName("split_bills_deleted") val splitBillsDeleted: Int = 0
)

/** 修改密码请求，对应 `ChangePasswordRequest` */
data class ChangePasswordRequest(
    @SerializedName("old_password") val oldPassword: String = "",
    @SerializedName("new_password") val newPassword: String = ""
)

/** 注销账号请求，对应 `DeleteAccountRequest` */
data class DeleteAccountRequest(
    @SerializedName("password") val password: String = ""
)
