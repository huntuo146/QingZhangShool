package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * 认证与演示数据 DTO，字段严格对齐后端 Pydantic v2 Schema：
 * `backend/app/schemas/auth.py` 与 `backend/app/schemas/demo.py`（蛇形命名）。
 */

/** 登录请求体（兼容用户名或已验证邮箱，预留 ESA 人机校验字段） */
data class CredentialsRequest(
    @SerializedName("username") val username: String,
    @SerializedName("password") val password: String,
    @SerializedName("captcha_token") val captchaToken: String? = null,
    @SerializedName("captcha_scene") val captchaScene: String? = null
)

/** 注册请求体（强制 6 位邮箱验证码，预留 ESA 人机校验字段） */
data class RegisterRequest(
    @SerializedName("username") val username: String,
    @SerializedName("password") val password: String,
    @SerializedName("email") val email: String,
    @SerializedName("email_code") val emailCode: String,
    @SerializedName("captcha_token") val captchaToken: String? = null,
    @SerializedName("captcha_scene") val captchaScene: String? = null
)

/** 用户公开信息，对应 `UserOut` */
data class UserOut(
    @SerializedName("id") val id: Int = 0,
    @SerializedName("username") val username: String = "",
    @SerializedName("email") val email: String? = null,
    @SerializedName("email_verified") val emailVerified: Boolean = false,
    @SerializedName("created_at") val createdAt: String = ""
)

/** 登录 / 注册 / 改密成功响应，对应 `TokenResponse` */
data class TokenResponse(
    @SerializedName("access_token") val accessToken: String = "",
    @SerializedName("token_type") val tokenType: String = "bearer",
    @SerializedName("user") val user: UserOut = UserOut()
)

/** 公开的人机验证配置，对应 `CaptchaPublicConfigOut` */
data class CaptchaPublicConfigOut(
    @SerializedName("enabled") val enabled: Boolean = false,
    @SerializedName("provider") val provider: String = "none",
    @SerializedName("scene_id") val sceneId: String = "",
    @SerializedName("scene_ids") val sceneIds: Map<String, String> = emptyMap(),
    @SerializedName("prefix") val prefix: String = "",
    @SerializedName("verify_url") val verifyUrl: String = "",
    @SerializedName("scenes") val scenes: List<String> = emptyList()
) {
    /** 当前场景对应的真实 SceneId（优先按场景映射取，未命中回退通用 sceneId） */
    fun resolveSceneId(scene: String): String {
        val key = scene.trim().lowercase()
        return sceneIds[key]?.trim()?.takeIf { it.isNotEmpty() }
            ?: sceneIds.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value?.trim()?.takeIf { it.isNotEmpty() }
            ?: sceneId.trim()
    }

    /** 当前场景是否需要在客户端拉起交互式人机验证（esa_ai_captcha / aliyun_captcha / webhook） */
    fun requiresInteractiveChallenge(scene: String): Boolean {
        if (!enabled) return false
        val p = provider.trim().lowercase()
        if (p != "esa_ai_captcha" && p != "aliyun_captcha" && p != "webhook") return false
        return scenes.any { it.equals(scene, ignoreCase = true) }
    }
}

/** 公开认证安全策略，对应 `AuthSecurityConfigOut` */
data class AuthSecurityConfigOut(
    @SerializedName("email_verification_required") val emailVerificationRequired: Boolean = true,
    @SerializedName("email_code_ttl_seconds") val emailCodeTtlSeconds: Int = 600,
    @SerializedName("email_code_cooldown_seconds") val emailCodeCooldownSeconds: Int = 60,
    @SerializedName("captcha") val captcha: CaptchaPublicConfigOut = CaptchaPublicConfigOut()
)

/** 发送 6 位邮箱验证码请求，对应 `SendEmailCodeRequest` */
data class SendEmailCodeRequest(
    @SerializedName("purpose") val purpose: String,
    @SerializedName("email") val email: String? = null,
    @SerializedName("captcha_token") val captchaToken: String? = null,
    @SerializedName("captcha_scene") val captchaScene: String? = null
)

/** 发送验证码响应，对应 `SendEmailCodeResponse` */
data class SendEmailCodeResponse(
    @SerializedName("message") val message: String = "",
    @SerializedName("masked_email") val maskedEmail: String = "",
    @SerializedName("cooldown_seconds") val cooldownSeconds: Int = 60,
    @SerializedName("expires_in_seconds") val expiresInSeconds: Int = 600
)

/** 老账号绑定或更换验证邮箱请求，对应 `BindEmailRequest` */
data class BindEmailRequest(
    @SerializedName("email") val email: String,
    @SerializedName("email_code") val emailCode: String,
    @SerializedName("password") val password: String
)

/** 忘记密码重置请求，对应 `ResetPasswordRequest` */
data class ResetPasswordRequest(
    @SerializedName("email") val email: String,
    @SerializedName("email_code") val emailCode: String,
    @SerializedName("new_password") val newPassword: String,
    @SerializedName("captcha_token") val captchaToken: String? = null,
    @SerializedName("captcha_scene") val captchaScene: String? = null
)

/** 忘记密码重置响应，对应 `ResetPasswordResponse` */
data class ResetPasswordResponse(
    @SerializedName("message") val message: String = ""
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

/** 修改密码请求，对应 `ChangePasswordRequest`（强制邮箱验证码） */
data class ChangePasswordRequest(
    @SerializedName("old_password") val oldPassword: String = "",
    @SerializedName("new_password") val newPassword: String = "",
    @SerializedName("email_code") val emailCode: String = ""
)

/** 注销账号请求，对应 `DeleteAccountRequest` */
data class DeleteAccountRequest(
    @SerializedName("password") val password: String = ""
)
