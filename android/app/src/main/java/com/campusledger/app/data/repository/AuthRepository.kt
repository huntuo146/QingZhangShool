package com.campusledger.app.data.repository

import com.campusledger.app.core.AppPreferences
import com.campusledger.app.core.UrlNormalizer
import com.campusledger.app.data.remote.ApiErrorParser
import com.campusledger.app.data.remote.ApiService
import com.campusledger.app.data.remote.HealthResponse
import com.campusledger.app.data.remote.dto.AuthSecurityConfigOut
import com.campusledger.app.data.remote.dto.BindEmailRequest
import com.campusledger.app.data.remote.dto.ChangePasswordRequest
import com.campusledger.app.data.remote.dto.CredentialsRequest
import com.campusledger.app.data.remote.dto.DeleteAccountRequest
import com.campusledger.app.data.remote.dto.DemoClearResponse
import com.campusledger.app.data.remote.dto.DemoLoadResponse
import com.campusledger.app.data.remote.dto.RegisterRequest
import com.campusledger.app.data.remote.dto.ResetPasswordRequest
import com.campusledger.app.data.remote.dto.ResetPasswordResponse
import com.campusledger.app.data.remote.dto.SendEmailCodeRequest
import com.campusledger.app.data.remote.dto.SendEmailCodeResponse
import com.campusledger.app.data.remote.dto.TokenResponse
import com.campusledger.app.data.remote.dto.UserOut
import kotlinx.coroutines.CancellationException
import retrofit2.HttpException

/**
 * 认证与服务器配置仓库。
 *
 * 统一约定：
 * - [CancellationException] 原样重抛，保证协程取消语义不被吞掉
 * - 其他异常一律转成 `Result.failure(IllegalStateException(用户可读文案, 原异常))`
 * - 会话（token / username / email）持久化在 [AppPreferences]
 */
class AuthRepository(
    private val api: ApiService,
    private val prefs: AppPreferences
) {

    // ---------------- 本地会话查询 ----------------

    fun isLoggedIn(): Boolean = !prefs.token.isNullOrBlank()

    fun currentUsername(): String? = prefs.username

    fun currentEmail(): String? = prefs.userEmail

    fun isEmailVerified(): Boolean = prefs.emailVerified

    fun getServerBaseUrl(): String = prefs.serverBaseUrl

    /** 校验并保存服务器地址（非法地址返回 failure，不写入） */
    fun saveServerBaseUrl(raw: String): Result<String> {
        val normalized = UrlNormalizer.normalizeBaseUrl(raw)
        normalized.onSuccess { prefs.serverBaseUrl = it }
        return normalized
    }

    /** 恢复安装包内置默认服务器地址 */
    fun resetServerBaseUrlToDefault(): String = prefs.resetServerBaseUrlToDefault()

    // ---------------- 远端调用 ----------------

    suspend fun checkHealth(): Result<HealthResponse> = safeApiCall { api.health() }

    /** 拉取公开认证安全策略（邮箱验证与 ESA 人机验证配置） */
    suspend fun fetchSecurityConfig(): Result<AuthSecurityConfigOut> =
        safeApiCall { api.getAuthSecurityConfig() }

    /** 发送 6 位邮箱验证码（register / bind_email / change_password / reset_password） */
    suspend fun sendEmailCode(
        purpose: String,
        email: String? = null,
        captchaToken: String? = null,
        captchaScene: String? = null
    ): Result<SendEmailCodeResponse> = safeApiCall {
        val cleanToken = captchaToken?.trim()?.takeIf { it.isNotEmpty() }
        api.sendEmailCode(
            body = SendEmailCodeRequest(
                purpose = purpose,
                email = email?.trim()?.takeIf { it.isNotEmpty() },
                captchaToken = cleanToken,
                captchaScene = captchaScene?.trim()?.takeIf { it.isNotEmpty() }
            ),
            captchaVerifyParam = cleanToken
        )
    }

    suspend fun login(
        username: String,
        password: String,
        captchaToken: String? = null,
        captchaScene: String? = null
    ): Result<TokenResponse> = safeApiCall {
        val cleanToken = captchaToken?.trim()?.takeIf { it.isNotEmpty() }
        api.login(
            body = CredentialsRequest(
                username = username.trim(),
                password = password,
                captchaToken = cleanToken,
                captchaScene = captchaScene?.trim()?.takeIf { it.isNotEmpty() }
            ),
            captchaVerifyParam = cleanToken
        )
    }.map { response ->
        persistSession(response)
        response
    }

    suspend fun register(
        username: String,
        password: String,
        email: String,
        emailCode: String,
        captchaToken: String? = null,
        captchaScene: String? = null
    ): Result<TokenResponse> = safeApiCall {
        val cleanToken = captchaToken?.trim()?.takeIf { it.isNotEmpty() }
        api.register(
            body = RegisterRequest(
                username = username.trim(),
                password = password,
                email = email.trim(),
                emailCode = emailCode.trim(),
                captchaToken = cleanToken,
                captchaScene = captchaScene?.trim()?.takeIf { it.isNotEmpty() }
            ),
            captchaVerifyParam = cleanToken
        )
    }.map { response ->
        persistSession(response)
        response
    }

    /** 获取当前用户信息，并同步刷新本地用户名与邮箱状态 */
    suspend fun fetchMe(): Result<UserOut> =
        safeApiCall { api.me() }
            .map { user ->
                persistUser(user)
                user
            }

    /** 老账号绑定验证邮箱或更换邮箱 */
    suspend fun bindEmail(
        email: String,
        emailCode: String,
        password: String
    ): Result<UserOut> = safeApiCall {
        api.bindEmail(
            BindEmailRequest(
                email = email.trim(),
                emailCode = emailCode.trim(),
                password = password
            )
        )
    }.map { user ->
        persistUser(user)
        user
    }

    /** 忘记密码：通过已验证邮箱验证码重置登录密码 */
    suspend fun resetPassword(
        email: String,
        emailCode: String,
        newPassword: String,
        captchaToken: String? = null,
        captchaScene: String? = null
    ): Result<ResetPasswordResponse> = safeApiCall {
        val cleanToken = captchaToken?.trim()?.takeIf { it.isNotEmpty() }
        api.resetPassword(
            body = ResetPasswordRequest(
                email = email.trim(),
                emailCode = emailCode.trim(),
                newPassword = newPassword,
                captchaToken = cleanToken,
                captchaScene = captchaScene?.trim()?.takeIf { it.isNotEmpty() }
            ),
            captchaVerifyParam = cleanToken
        )
    }

    suspend fun loadDemoData(): Result<DemoLoadResponse> = safeApiCall { api.loadDemoData() }

    suspend fun clearDemoData(): Result<DemoClearResponse> = safeApiCall { api.clearDemoData() }

    /** 强制邮箱验证修改密码：成功后后端签发新 token，本地会话立即替换为新 token */
    suspend fun changePassword(
        oldPassword: String,
        newPassword: String,
        emailCode: String
    ): Result<TokenResponse> = safeApiCall {
        api.changePassword(
            ChangePasswordRequest(
                oldPassword = oldPassword,
                newPassword = newPassword,
                emailCode = emailCode.trim()
            )
        )
    }.map { response ->
        persistSession(response)
        response
    }

    /** 注销账号：校验当前密码成功后清空本地会话 */
    suspend fun deleteAccount(password: String): Result<Unit> =
        safeApiCall {
            val response = api.deleteAccount(DeleteAccountRequest(password = password))
            if (!response.isSuccessful) {
                throw HttpException(response)
            }
        }.map {
            prefs.clearSession()
        }

    /** 退出登录：只清会话，保留服务器地址与 AI 配置 */
    fun logout() {
        prefs.clearSession()
    }

    // ---------------- 内部实现 ----------------

    private fun persistSession(response: TokenResponse) {
        if (response.accessToken.isNotBlank()) {
            prefs.token = response.accessToken
        }
        persistUser(response.user)
    }

    private fun persistUser(user: UserOut) {
        if (user.username.isNotBlank()) {
            prefs.username = user.username
        }
        prefs.userEmail = user.email?.trim()?.takeIf { it.isNotEmpty() }
        prefs.emailVerified = user.emailVerified
    }

    private suspend fun <T> safeApiCall(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(IllegalStateException(ApiErrorParser.extractMessage(e), e))
        }
}
